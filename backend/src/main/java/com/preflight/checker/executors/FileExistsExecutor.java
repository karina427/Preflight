package com.preflight.checker.executors;

import com.preflight.checker.CheckExecutor;
import com.preflight.checker.CheckOutcome;
import com.preflight.checker.CheckSpec;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * file_exists / dir_exists / dir_absent 执行器。
 * 支持 glob 模式（如 src/&#42;&#42;/&#42;.java）。
 */
@Component
public class FileExistsExecutor implements CheckExecutor {

    @Override
    public String type() {
        // 一个执行器服务多种类型，由 CheckerRegistry 按类型分别注册；
        // 这里返回主类型，其余在 CheckerRunner 内分派（见 CheckerRunner.dispatch）
        return "file_exists";
    }

    public CheckOutcome executeTyped(CheckSpec spec, Path workspace, String type) {
        long start = System.currentTimeMillis();
        try {
            String rel = spec.getPath();
            boolean isDir = "dir_exists".equals(type) || "dir_absent".equals(type);
            boolean expectAbsent = "file_absent".equals(type) || "dir_absent".equals(type);

            List<Path> matched = resolve(workspace, rel, isDir);
            boolean exists = !matched.isEmpty();

            int ms = (int) (System.currentTimeMillis() - start);

            if (expectAbsent) {
                if (exists) {
                    String hit = matched.stream().limit(3)
                            .map(p -> workspace.relativize(p).toString().replace('\\', '/'))
                            .collect(Collectors.joining(", "));
                    return CheckOutcome.fail(ms, "发现不应存在的路径: " + hit,
                            spec.getHint() != null ? spec.getHint() : "该路径不应提交，请加入 .gitignore 并从提交包中移除");
                }
                return CheckOutcome.pass(ms, "确认不存在: " + rel);
            }

            // exists 类
            int need = spec.getMinCount() != null ? spec.getMinCount() : 1;
            if (matched.size() < need) {
                return CheckOutcome.fail(ms,
                        "期望至少 " + need + " 个匹配，实际 " + matched.size() + " 个：" + rel,
                        spec.getHint() != null ? spec.getHint() : "确认路径是否正确、文件是否已提交");
            }
            String found = matched.stream().limit(5)
                    .map(p -> workspace.relativize(p).toString().replace('\\', '/'))
                    .collect(Collectors.joining(", "));
            return CheckOutcome.pass(ms, "匹配 " + matched.size() + " 项: " + found);
        } catch (Exception e) {
            int ms = (int) (System.currentTimeMillis() - start);
            return CheckOutcome.fail(ms, "执行出错: " + e.getMessage(), spec.getHint());
        }
    }

    @Override
    public CheckOutcome execute(CheckSpec spec, Path workspace) {
        return executeTyped(spec, workspace, spec.getType());
    }

    /**
     * 解析路径，支持 glob 与普通路径。
     * 关键：解析结果必须仍在 workspace 内，防路径穿越。
     */
    static List<Path> resolve(Path workspace, String rel, boolean isDir) throws IOException {
        if (rel == null || rel.isBlank()) {
            return List.of();
        }
        Path root = workspace.toAbsolutePath().normalize();

        boolean isGlob = rel.contains("*") || rel.contains("?");
        if (!isGlob) {
            Path target = root.resolve(rel).normalize();
            if (!target.startsWith(root)) {
                throw new IOException("路径越界: " + rel);
            }
            if (Files.exists(target)) {
                if (isDir && !Files.isDirectory(target)) {
                    return List.of();
                }
                return List.of(target);
            }
            return List.of();
        }

        // glob：用 walk 加 matcher，最多展开 500 条
        PathMatcher matcher = root.getFileSystem().getPathMatcher("glob:" + rel);
        try (Stream<Path> s = Files.walk(root, 12)) {
            return s.filter(p -> !p.equals(root))
                    .filter(p -> {
                        Path r = root.relativize(p);
                        return matcher.matches(r);
                    })
                    .filter(p -> !isDir || Files.isDirectory(p))
                    .limit(500)
                    .collect(Collectors.toList());
        }
    }
}
