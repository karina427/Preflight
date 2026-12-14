package com.preflight.service;

import com.preflight.checker.CheckerRunner;
import com.preflight.checker.SafeUnzipper;
import com.preflight.common.BizException;
import com.preflight.common.PageResult;
import com.preflight.common.UserContext;
import com.preflight.config.PreflightProperties;
import com.preflight.entity.Assignment;
import com.preflight.entity.CheckResult;
import com.preflight.entity.CheckRun;
import com.preflight.entity.Submission;
import com.preflight.mapper.CheckRunMapper;
import com.preflight.mapper.SubmissionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 提交与检查结果。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubmissionService {

    private final SubmissionMapper submissionMapper;
    private final CheckRunMapper checkRunMapper;
    private final AssignmentService assignmentService;
    private final SafeUnzipper unzipper;
    private final CheckerRunner checkerRunner;
    private final PreflightProperties props;

    /**
     * 上传提交：落盘 → 安全校验 → 解压 → 建记录 → 入队。
     *
     * 注意：此处刻意不加 @Transactional。
     * 因为任务会立刻投递给另一个线程池执行，若本方法仍在事务中，
     * 记录尚未提交，执行线程按 id 查不到该提交（会打印"提交不存在"）。
     * 上传流程中的写操作各自独立提交即可，不存在跨表一致性要求。
     */
    public Map<String, Object> upload(Long assignmentId, MultipartFile file) {
        Assignment a = assignmentService.requireAccessible(assignmentId);

        if (UserContext.isTeacher()) {
            throw BizException.forbidden("教师账号不能提交作业");
        }
        if (a.getCurrentSpecId() == null) {
            throw BizException.of("该作业尚未发布验收清单，请联系教师");
        }
        if (file == null || file.isEmpty()) {
            throw BizException.of("未选择文件");
        }

        // 大小校验
        long maxBytes = (a.getMaxSizeMb() == null ? 20 : a.getMaxSizeMb()) * 1024L * 1024L;
        if (file.getSize() > maxBytes) {
            throw new BizException(413, "文件超过大小限制（" + a.getMaxSizeMb() + "MB）");
        }

        // 频率限制：60 秒内不可重复提交
        LocalDateTime last = submissionMapper.lastSubmitTime(assignmentId, UserContext.id());
        if (last != null && Duration.between(last, LocalDateTime.now()).getSeconds() < 60) {
            throw new BizException(429, "提交过于频繁，请 1 分钟后再试");
        }

        // 截止时间校验
        if (a.getDueAt() != null && LocalDateTime.now().isAfter(a.getDueAt())
                && Boolean.FALSE.equals(a.getAllowLate())) {
            throw BizException.of("已过截止时间且该作业不允许迟交");
        }

        Long submissionId = null;
        try {
            // 目录结构：workspace/{assignmentId}/{studentId}_{ts}/  上传包与解压目录同级
            Path base = Paths.get(props.getWorkspace().getRoot()).toAbsolutePath().normalize()
                    .resolve(String.valueOf(assignmentId))
                    .resolve(UserContext.id() + "_" + System.currentTimeMillis());
            Files.createDirectories(base);

            Path zipPath = base.resolve("submission.zip");
            String sha256 = saveWithHash(file, zipPath);

            if (!SafeUnzipper.isZip(zipPath)) {
                Files.deleteIfExists(zipPath);
                throw BizException.of("只接受 zip 格式（文件头校验失败）");
            }

            // 解压到同级 extract 目录
            Path extractDir = base.resolve("extract");
            int entries = unzipper.unzip(zipPath, extractDir);
            log.info("解压 {} 个条目到 {}", entries, extractDir);

            // 建立提交记录
            Submission sub = new Submission();
            sub.setAssignmentId(assignmentId);
            sub.setStudentId(UserContext.id());
            sub.setSpecId(a.getCurrentSpecId());
            sub.setFilePath(extractDir.toString());   // 存解压目录，执行器以此为 workspace
            sub.setFileSize(file.getSize());
            sub.setFileSha256(sha256);
            sub.setStatus("QUEUED");
            submissionMapper.insert(sub);
            submissionId = sub.getId();

            // 建立检查运行记录
            CheckRun run = new CheckRun();
            run.setSubmissionId(submissionId);
            run.setSpecId(a.getCurrentSpecId());
            run.setStatus("QUEUED");
            run.setTotalChecks(0);
            checkRunMapper.insert(run);

            // 入队
            checkerRunner.submit(submissionId);

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("submissionId", submissionId);
            out.put("status", "QUEUED");
            return out;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("上传处理失败", e);
            throw BizException.of("上传处理失败：" + e.getMessage());
        }
    }

    public Map<String, Object> status(Long submissionId) {
        Submission sub = requireAccessible(submissionId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", sub.getId());
        out.put("status", sub.getStatus());
        out.put("score", sub.getScore());
        out.put("submittedAt", sub.getSubmittedAt());
        out.put("startedAt", sub.getStartedAt());
        out.put("finishedAt", sub.getFinishedAt());
        out.put("errorMessage", sub.getErrorMessage());

        CheckRun run = checkRunMapper.findBySubmissionId(submissionId);
        if (run != null) {
            Map<String, Object> progress = new LinkedHashMap<>();
            progress.put("current", run.getFinishedChecks());
            progress.put("total", run.getTotalChecks());
            progress.put("currentCheckName", run.getCurrentCheck());
            out.put("progress", progress);
        }
        return out;
    }

    public Map<String, Object> results(Long submissionId) {
        Submission sub = requireAccessible(submissionId);
        CheckRun run = checkRunMapper.findBySubmissionId(submissionId);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("submissionId", sub.getId());
        out.put("status", sub.getStatus());
        out.put("score", sub.getScore());
        out.put("passedCount", sub.getPassedCount());
        out.put("totalErrorChecks", sub.getErrorTotal());
        out.put("errorMessage", sub.getErrorMessage());
        if (run == null) {
            out.put("results", List.of());
            return out;
        }

        List<CheckResult> rs = checkRunMapper.findResults(run.getId());
        List<Map<String, Object>> items = new ArrayList<>();
        for (CheckResult r : rs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("key", r.getCheckKey());
            m.put("name", r.getCheckName());
            m.put("type", r.getCheckType());
            m.put("severity", r.getSeverity());
            m.put("status", r.getStatus());
            m.put("durationMs", r.getDurationMs());
            m.put("outputSummary", r.getOutputSummary());
            m.put("hint", r.getHint());
            m.put("sortOrder", r.getSortOrder());
            items.add(m);
        }
        out.put("results", items);
        out.put("specId", run.getSpecId());
        return out;
    }

    public List<Map<String, Object>> mySubmissions(Long assignmentId) {
        assignmentService.requireAccessible(assignmentId);
        List<Submission> list = submissionMapper.findByAssignmentAndStudent(assignmentId, UserContext.id());
        List<Map<String, Object>> out = new ArrayList<>();
        for (Submission s : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("status", s.getStatus());
            m.put("score", s.getScore());
            m.put("passedCount", s.getPassedCount());
            m.put("errorTotal", s.getErrorTotal());
            m.put("submittedAt", s.getSubmittedAt());
            out.add(m);
        }
        return out;
    }

    public PageResult<Map<String, Object>> listLatest(Long assignmentId, String status, int page, int size) {
        Assignment a = assignmentService.requireAccessible(assignmentId);
        assignmentService.requireTeacherOwner(a);

        int offset = (Math.max(page, 1) - 1) * size;
        List<Map<String, Object>> list = submissionMapper.listLatestByAssignment(assignmentId, status, offset, size);
        int total = submissionMapper.countLatestByAssignment(assignmentId, status);
        return PageResult.of(list, total, page, size);
    }

    /**
     * 权限：学生只能看自己的提交，教师可看本课程全部。
     */
    public Submission requireAccessible(Long submissionId) {
        Submission sub = submissionMapper.findById(submissionId);
        if (sub == null) {
            throw BizException.notFound("提交记录");
        }
        assignmentService.requireAccessible(sub.getAssignmentId());
        if (!UserContext.isTeacher() && !sub.getStudentId().equals(UserContext.id())) {
            throw BizException.forbidden("无权查看他人提交");
        }
        return sub;
    }

    /**
     * 教师重跑检查。
     * 同样不加 @Transactional：记录需先提交，另一线程才能读到。
     */
    public Map<String, Object> regrade(Long submissionId) {
        Submission old = requireAccessible(submissionId);
        Assignment a = assignmentService.requireAccessible(old.getAssignmentId());
        assignmentService.requireTeacherOwner(a);

        if (a.getCurrentSpecId() == null) {
            throw BizException.of("该作业尚未发布清单");
        }

        // 复制一条新的提交记录，用最新清单重新跑
        Submission sub = new Submission();
        sub.setAssignmentId(old.getAssignmentId());
        sub.setStudentId(old.getStudentId());
        sub.setSpecId(a.getCurrentSpecId());
        sub.setFilePath(old.getFilePath());
        sub.setFileSize(old.getFileSize());
        sub.setFileSha256(old.getFileSha256());
        sub.setStatus("QUEUED");
        submissionMapper.insert(sub);

        CheckRun run = new CheckRun();
        run.setSubmissionId(sub.getId());
        run.setSpecId(a.getCurrentSpecId());
        run.setStatus("QUEUED");
        run.setTotalChecks(0);
        checkRunMapper.insert(run);

        checkerRunner.submit(sub.getId());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("newSubmissionId", sub.getId());
        return out;
    }

    private String saveWithHash(MultipartFile file, Path target) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = file.getInputStream();
             DigestInputStream dis = new DigestInputStream(in, md)) {
            Files.copy(dis, target, StandardCopyOption.REPLACE_EXISTING);
        }
        return HexFormat.of().formatHex(md.digest());
    }
}
