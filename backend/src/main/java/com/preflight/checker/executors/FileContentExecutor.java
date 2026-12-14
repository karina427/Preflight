package com.preflight.checker.executors;

import com.preflight.checker.CheckExecutor;
import com.preflight.checker.CheckOutcome;
import com.preflight.checker.CheckSpec;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * file_contains / file_regex 执行器。
 */
@Component
public class FileContentExecutor implements CheckExecutor {

    private static final int DEFAULT_MAX_KB = 512;

    @Override
    public String type() {
        return "file_contains";
    }

    @Override
    public CheckOutcome execute(CheckSpec spec, Path workspace) {
        long start = System.currentTimeMillis();
        try {
            List<Path> targets = FileExistsExecutor.resolve(workspace, spec.getPath(), false);
            if (targets.isEmpty()) {
                return CheckOutcome.fail((int) (System.currentTimeMillis() - start),
                        "文件不存在: " + spec.getPath(),
                        spec.getHint() != null ? spec.getHint() : "确认该文件是否已提交");
            }
            Path file = targets.get(0);

            long maxBytes = (spec.getMaxSizeKb() != null ? spec.getMaxSizeKb() : DEFAULT_MAX_KB) * 1024L;
            long size = Files.size(file);
            if (size > maxBytes) {
                return CheckOutcome.warn((int) (System.currentTimeMillis() - start),
                        "文件过大（" + (size / 1024) + "KB），跳过内容检查",
                        "该文件不应如此大，确认是否误提交了构建产物");
            }

            String content = Files.readString(file, StandardCharsets.UTF_8);
            int ms = (int) (System.currentTimeMillis() - start);

            if ("file_regex".equals(spec.getType())) {
                Pattern p = Pattern.compile(spec.getPattern(), Pattern.MULTILINE);
                Matcher m = p.matcher(content);
                int count = 0;
                while (m.find()) {
                    count++;
                    if (count > 1000) {
                        break;
                    }
                }
                int need = spec.getMinMatches() != null ? spec.getMinMatches() : 1;
                if (count < need) {
                    return CheckOutcome.fail(ms,
                            "正则命中 " + count + " 次，期望至少 " + need + " 次：" + spec.getPattern(),
                            spec.getHint() != null ? spec.getHint() : "按清单要求补充相关内容");
                }
                return CheckOutcome.pass(ms, "正则命中 " + count + " 次");
            }

            // file_contains：所有 patterns 都要命中
            List<String> missing = new ArrayList<>();
            for (String pat : spec.getPatterns()) {
                if (!content.contains(pat)) {
                    missing.add(pat);
                }
            }
            if (!missing.isEmpty()) {
                return CheckOutcome.fail(ms,
                        "缺少以下内容: " + String.join(" | ", missing),
                        spec.getHint() != null ? spec.getHint() : "在 " + spec.getPath() + " 中补充："
                                + String.join("、", missing));
            }
            return CheckOutcome.pass(ms, "全部 " + spec.getPatterns().size() + " 项内容均存在");
        } catch (Exception e) {
            return CheckOutcome.fail((int) (System.currentTimeMillis() - start),
                    "执行出错: " + e.getMessage(), spec.getHint());
        }
    }
}
