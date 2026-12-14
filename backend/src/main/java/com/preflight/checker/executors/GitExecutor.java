package com.preflight.checker.executors;

import com.preflight.checker.CheckExecutor;
import com.preflight.checker.CheckOutcome;
import com.preflight.checker.CheckSpec;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * git 检查：提交数、提交信息、大文件。
 * 说明：zip 包通常不含 .git，此时该条记为 skipped 并在输出中说明原因，
 * 而不是判学生不合格 —— 这也是"环境不给力不算学生错"的一致原则。
 */
@Component
public class GitExecutor implements CheckExecutor {

    @Override
    public String type() {
        return "git";
    }

    @Override
    public CheckOutcome execute(CheckSpec spec, Path workspace) {
        long start = System.currentTimeMillis();
        try {
            Path gitDir = workspace.resolve(".git");
            if (!Files.isDirectory(gitDir)) {
                return CheckOutcome.skipped("提交包中不含 .git 目录，无法检查 Git 历史（不计入通过率分母）");
            }

            // 提交数
            String countOut = run(workspace, List.of("git", "rev-list", "--count", "HEAD"), 20);
            int commits;
            try {
                commits = Integer.parseInt(countOut.trim());
            } catch (Exception e) {
                return CheckOutcome.skipped("无法解析 git 提交数: " + countOut.trim());
            }

            int need = spec.getMinCommits() != null ? spec.getMinCommits() : 1;
            int ms = (int) (System.currentTimeMillis() - start);
            if (commits < need) {
                return CheckOutcome.fail(ms, "提交数 " + commits + "，期望至少 " + need,
                        spec.getHint() != null ? spec.getHint() : "养成小步提交习惯，每次完成一个小功能就提交一次");
            }

            // 提交信息
            if (Boolean.TRUE.equals(spec.getRequireMessage())) {
                String logOut = run(workspace, List.of("git", "log", "--format=%s", "-n", "20"), 20);
                long emptyOrShort = logOut.lines()
                        .filter(l -> l.trim().length() < 4)
                        .count();
                if (emptyOrShort > 0) {
                    return CheckOutcome.warn((int) (System.currentTimeMillis() - start),
                            "有 " + emptyOrShort + " 条提交信息过短（少于 4 字）",
                            "提交信息写清\"做了什么\"，例如 fix: 修复登录接口 500");
                }
            }

            // 大文件
            if (spec.getNoLargeFileMb() != null) {
                long limit = spec.getNoLargeFileMb() * 1024L * 1024L;
                String[] big = Files.walk(workspace)
                        .filter(Files::isRegularFile)
                        .filter(p -> {
                            try {
                                return Files.size(p) > limit && !p.toString().contains("\\node_modules\\");
                            } catch (Exception ex) {
                                return false;
                            }
                        })
                        .limit(5)
                        .map(p -> {
                            try {
                                return workspace.relativize(p) + "(" + (Files.size(p) / 1024 / 1024) + "MB)";
                            } catch (Exception ex) {
                                return workspace.relativize(p).toString();
                            }
                        })
                        .toArray(String[]::new);
                if (big.length > 0) {
                    return CheckOutcome.warn((int) (System.currentTimeMillis() - start),
                            "存在超过 " + spec.getNoLargeFileMb() + "MB 的文件: " + String.join(", ", big),
                            "大文件不应进仓库，考虑用 .gitignore 排除或使用 Git LFS");
                }
            }

            return CheckOutcome.pass((int) (System.currentTimeMillis() - start),
                    "提交数 " + commits + "，符合要求（≥" + need + "）");
        } catch (Exception e) {
            return CheckOutcome.skipped("Git 检查异常: " + e.getMessage());
        }
    }

    private String run(Path cwd, List<String> cmd, int timeoutSec) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(cwd.toFile());
        pb.redirectErrorStream(true);
        Process p = pb.start();
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null && sb.length() < 4000) {
                sb.append(line).append('\n');
            }
        }
        boolean done = p.waitFor(timeoutSec, TimeUnit.SECONDS);
        if (!done) {
            p.destroyForcibly();
            throw new RuntimeException("执行超时");
        }
        return sb.toString();
    }
}
