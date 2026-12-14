package com.preflight.checker;

import com.preflight.checker.executors.FileContentExecutor;
import com.preflight.checker.executors.FileExistsExecutor;
import com.preflight.checker.executors.GitExecutor;
import com.preflight.common.BizException;
import com.preflight.config.PreflightProperties;
import com.preflight.entity.CheckResult;
import com.preflight.entity.CheckRun;
import com.preflight.entity.CheckStat;
import com.preflight.entity.Spec;
import com.preflight.entity.Submission;
import com.preflight.mapper.CheckRunMapper;
import com.preflight.mapper.CheckStatMapper;
import com.preflight.mapper.SpecMapper;
import com.preflight.mapper.SubmissionMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 检查调度器。
 *
 * 设计要点：
 *  - 有界阻塞队列（容量 50）+ 固定线程池（2 线程，2C2G 机器上限），防止提交洪峰拖垮服务器
 *  - 单条检查完成即写库并更新进度，前端轮询能看到实时进展
 *  - 服务重启后扫描 QUEUED/RUNNING 记录重新入队（见 restoreUnfinished）
 *  - 每条结果完成后增量更新 pf_check_stat，教师端分布图查询 O(1)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CheckerRunner {

    private final PreflightProperties props;
    private final SpecParser specParser;
    private final SubmissionMapper submissionMapper;
    private final CheckRunMapper checkRunMapper;
    private final CheckStatMapper checkStatMapper;
    private final SpecMapper specMapper;

    private final FileExistsExecutor fileExistsExecutor;
    private final FileContentExecutor fileContentExecutor;
    private final GitExecutor gitExecutor;
    private final com.preflight.checker.executors.CommandExecutor commandExecutor;

    private ThreadPoolExecutor pool;
    private final AtomicInteger seq = new AtomicInteger();

    @PostConstruct
    void init() {
        int threads = Math.max(1, props.getChecker().getThreads());
        int capacity = Math.max(1, props.getChecker().getQueueCapacity());
        pool = new ThreadPoolExecutor(
                threads, threads,
                60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(capacity),
                r -> {
                    Thread t = new Thread(r, "pf-checker-" + seq.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.CallerRunsPolicy()
        );
        log.info("检查执行线程池已启动：threads={}, queueCapacity={}, dockerEnabled={}",
                threads, capacity, props.getChecker().isDockerEnabled());
    }

    @PreDestroy
    void shutdown() {
        if (pool != null) {
            pool.shutdownNow();
        }
    }

    public int queueSize() {
        return pool == null ? 0 : pool.getQueue().size();
    }

    public int activeCount() {
        return pool == null ? 0 : pool.getActiveCount();
    }

    /**
     * 提交任务入队。
     */
    public void submit(Long submissionId) {
        try {
            pool.execute(() -> runOne(submissionId));
        } catch (Exception e) {
            log.error("任务入队失败 submissionId={}", submissionId, e);
            submissionMapper.updateStatus(submissionId, "FAILED", "排队失败：" + e.getMessage());
        }
    }

    /**
     * 执行一份提交的全部检查。
     */
    public void runOne(Long submissionId) {
        Submission sub = submissionMapper.findById(submissionId);
        if (sub == null) {
            log.warn("提交不存在 {}", submissionId);
            return;
        }
        CheckRun run = checkRunMapper.findBySubmissionId(submissionId);
        if (run == null) {
            log.warn("检查运行记录不存在 submissionId={}", submissionId);
            return;
        }

        Path workspace = Paths.get(sub.getFilePath());
        try {
            // 1. 解析清单
            Spec spec = specMapper.findById(sub.getSpecId());
            if (spec == null) {
                fail(submissionId, run.getId(), "清单不存在（spec_id=" + sub.getSpecId() + "）");
                return;
            }
            SpecDocument doc = specParser.parse(spec.getYamlContent());
            if (!doc.isValid()) {
                fail(submissionId, run.getId(), "清单已损坏，无法执行：" + firstError(doc));
                return;
            }

            // 2. 定位工程根目录
            Path root = doc.getRoot() == null || ".".equals(doc.getRoot())
                    ? workspace
                    : workspace.resolve(doc.getRoot()).normalize();
            if (!Files.isDirectory(root)) {
                fail(submissionId, run.getId(), "清单指定的根目录不存在: " + doc.getRoot());
                return;
            }

            // 3. 标记开始
            LocalDateTime now = LocalDateTime.now();
            submissionMapper.updateStarted(submissionId, now);
            checkRunMapper.updateStarted(run.getId(), "RUNNING", now);

            List<CheckSpec> checks = doc.getChecks();
            checkRunMapper.updateProgress(run.getId(), 0, "准备中");

            int passed = 0;
            int errorTotal = 0;
            double scoreSum = 0;
            double weightSum = 0;

            for (int i = 0; i < checks.size(); i++) {
                CheckSpec cs = checks.get(i);
                checkRunMapper.updateProgress(run.getId(), i, cs.getName());

                CheckOutcome outcome;
                try {
                    outcome = dispatch(cs, root);
                } catch (Exception e) {
                    outcome = CheckOutcome.fail(0, "执行器异常: " + e.getMessage(), cs.getHint());
                }

                // 写结果
                CheckResult cr = new CheckResult();
                cr.setRunId(run.getId());
                cr.setCheckKey(cs.getKey());
                cr.setCheckName(cs.getName());
                cr.setCheckType(cs.getType());
                cr.setSeverity(cs.getSeverity());
                cr.setStatus(outcome.getStatus());
                cr.setDurationMs(outcome.getDurationMs());
                cr.setOutputSummary(outcome.getOutputSummary());
                cr.setHint(outcome.getHint() != null ? outcome.getHint() : cs.getHint());
                cr.setSortOrder(i);
                checkRunMapper.insertResult(cr);

                // 统计
                if ("error".equals(cs.getSeverity())) {
                    errorTotal++;
                    if ("pass".equals(outcome.getStatus())) {
                        passed++;
                    }
                    double w = cs.getWeight() == null ? 1.0 : cs.getWeight();
                    scoreSum += ("pass".equals(outcome.getStatus()) ? w : 0);
                    weightSum += w;
                }

                // 增量更新聚合统计
                try {
                    checkStatMapper.upsertIncrement(sub.getAssignmentId(), cs.getKey(), cs.getName(),
                            countOf(outcome.getStatus(), "pass"),
                            countOf(outcome.getStatus(), "fail"),
                            countOf(outcome.getStatus(), "warn"),
                            countOf(outcome.getStatus(), "skipped"),
                            outcome.getDurationMs());
                } catch (Exception e) {
                    log.warn("更新统计失败 checkKey={}", cs.getKey(), e);
                }

                checkRunMapper.updateProgress(run.getId(), i + 1, cs.getName());
            }

            // 4. 汇总
            double score = weightSum == 0 ? 0 : (scoreSum / weightSum) * 100;
            BigDecimal finalScore = BigDecimal.valueOf(score).setScale(1, RoundingMode.HALF_UP);

            submissionMapper.updateFinished(submissionId, "DONE", finalScore, passed, errorTotal, LocalDateTime.now());
            checkRunMapper.updateFinished(run.getId(), "DONE", LocalDateTime.now());

            log.info("检查完成 submissionId={} score={} passed={}/{}", submissionId, finalScore, passed, errorTotal);
        } catch (Exception e) {
            log.error("检查执行异常 submissionId={}", submissionId, e);
            fail(submissionId, run.getId(), "执行异常：" + e.getMessage());
        } finally {
            // 清理工作目录（保留 zip 原文供审计，只删解压目录）
            cleanupWorkspace(workspace);
        }
    }

    /**
     * 分派到具体执行器。一个执行器可服务多个类型（如 FileExistsExecutor 服务 4 种）。
     */
    private CheckOutcome dispatch(CheckSpec cs, Path root) {
        String type = cs.getType();
        return switch (type) {
            case "file_exists", "file_absent", "dir_exists", "dir_absent" ->
                    fileExistsExecutor.executeTyped(cs, root, type);
            case "file_contains", "file_regex" -> fileContentExecutor.execute(cs, root);
            case "git" -> gitExecutor.execute(cs, root);
            case "command" -> commandExecutor.execute(cs, root);
            case "json_schema", "yaml_parse" ->
                    CheckOutcome.skipped("该类型暂未实现，跳过");
            default -> CheckOutcome.skipped("未知类型: " + type);
        };
    }

    private void fail(Long submissionId, Long runId, String message) {
        LocalDateTime now = LocalDateTime.now();
        submissionMapper.updateFinished(submissionId, "FAILED", null, 0, 0, now);
        if (runId != null) {
            checkRunMapper.updateFinished(runId, "FAILED", now);
        }
        submissionMapper.updateStatus(submissionId, "FAILED", message);
    }

    private void cleanupWorkspace(Path workspace) {
        try {
            if (workspace != null && Files.exists(workspace)) {
                // 只删解压出的工程目录，zip 文件在上一级保留
                Files.walk(workspace)
                        .sorted(java.util.Comparator.reverseOrder())
                        .forEach(p -> {
                            try {
                                Files.deleteIfExists(p);
                            } catch (IOException ignored) {
                            }
                        });
            }
        } catch (Exception e) {
            log.warn("清理工作目录失败: {}", workspace, e);
        }
    }

    private static int countOf(String actual, String expected) {
        return expected.equals(actual) ? 1 : 0;
    }

    private static String firstError(SpecDocument doc) {
        if (!doc.getErrors().isEmpty()) {
            return doc.getErrors().get(0).getMessage();
        }
        return doc.getChecks().stream()
                .filter(c -> !c.isValid())
                .findFirst()
                .map(c -> c.getErrors().get(0))
                .orElse("未知错误");
    }

    /**
     * 服务重启恢复：把 QUEUED / RUNNING 状态的任务重新入队。
     * 这是可用性要求的具体实现（见 SRS 第 6 节）。
     */
    public void restoreUnfinished() {
        List<Submission> unfinished = submissionMapper.findUnfinished();
        if (unfinished.isEmpty()) {
            return;
        }
        log.info("发现 {} 个未完成任务，重新入队", unfinished.size());
        for (Submission s : unfinished) {
            submissionMapper.updateStatus(s.getId(), "QUEUED", null);
            submit(s.getId());
        }
    }
}
