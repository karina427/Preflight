package com.preflight.checker;

import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 清单 YAML 解析与校验。
 *
 * 三层校验：
 *  1. YAML 语法
 *  2. 结构与字段合法性（必填、类型、枚举）
 *  3. 安全性（路径越界、命令黑名单）
 *
 * 校验失败不抛异常，而是收集到 SpecDocument.errors 中返回，供在线编辑器逐条展示。
 */
@Component
public class SpecParser {

    /** 支持的检查类型 */
    private static final Set<String> TYPES = new HashSet<>(Arrays.asList(
            "command", "file_exists", "file_absent", "file_contains", "file_regex",
            "dir_exists", "dir_absent", "git", "json_schema", "yaml_parse"
    ));

    private static final Set<String> SEVERITIES = new HashSet<>(Arrays.asList("error", "warn", "info"));

    /** 命令黑名单：命中任意 token 即拒绝发布 */
    private static final Set<String> CMD_BLACKLIST = new HashSet<>(Arrays.asList(
            "rm", "rd", "rmdir", "del", "deltree", "format", "curl", "wget", "nc", "ncat",
            "netcat", "telnet", "scp", "rsync", "shutdown", "reboot", "mkfs", "dd",
            "chmod", "chown", "sudo", "su", "reg", "regedit", "taskkill", "schtasks",
            "powershell", "cmd", "bash", "sh", "zsh"
    ));

    private static final Pattern KEY_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{2,40}$");

    /** 路径越界特征 */
    private static final Pattern TRAVERSAL = Pattern.compile("(^|[/\\\\])\\.\\.([/\\\\]|$)|^[A-Za-z]:|^[/\\\\]{2}|^~");

    public SpecDocument parse(String yamlContent) {
        SpecDocument doc = new SpecDocument();
        if (yamlContent == null || yamlContent.isBlank()) {
            doc.getErrors().add(SpecDocument.SpecError.of("yamlContent", "内容为空"));
            return doc;
        }

        Object loaded;
        try {
            LoaderOptions opts = new LoaderOptions();
            opts.setAllowDuplicateKeys(false);
            opts.setMaxAliasesForCollections(50);
            Yaml yaml = new Yaml(new SafeConstructor(opts));
            loaded = yaml.load(yamlContent);
        } catch (Exception e) {
            doc.getErrors().add(SpecDocument.SpecError.of("yaml", "YAML 语法错误: " + firstLine(e.getMessage())));
            return doc;
        }

        if (!(loaded instanceof Map)) {
            doc.getErrors().add(SpecDocument.SpecError.of("yaml", "顶层必须是映射（key: value 结构）"));
            return doc;
        }

        Map<?, ?> root = (Map<?, ?>) loaded;

        // spec 标识
        Object spec = root.get("spec");
        if (spec == null) {
            doc.getErrors().add(SpecDocument.SpecError.of("spec", "缺少 spec 字段，应为 preflight"));
        } else if (!"preflight".equals(String.valueOf(spec))) {
            doc.getErrors().add(SpecDocument.SpecError.of("spec", "spec 必须为 preflight，当前为 " + spec));
        }
        doc.setSpec(spec == null ? null : String.valueOf(spec));

        // 规范版本
        Object ver = root.get("version");
        if (!(ver instanceof Integer)) {
            doc.getErrors().add(SpecDocument.SpecError.of("version", "version 必填且为整数（当前规范版本 1）"));
        } else {
            doc.setVersion((Integer) ver);
            if ((Integer) ver != 1) {
                doc.getErrors().add(SpecDocument.SpecError.of("version", "不支持的规范版本 " + ver + "，当前只支持 1"));
            }
        }

        // 名称
        Object name = root.get("name");
        if (name == null || String.valueOf(name).isBlank()) {
            doc.getErrors().add(SpecDocument.SpecError.of("name", "name 必填"));
        } else {
            String n = String.valueOf(name);
            if (n.length() > 60) {
                doc.getErrors().add(SpecDocument.SpecError.of("name", "name 超过 60 字"));
            }
            doc.setName(n);
        }

        // 分数线
        Object ps = root.get("pass_score");
        if (ps != null) {
            if (!(ps instanceof Integer) || (Integer) ps < 0 || (Integer) ps > 100) {
                doc.getErrors().add(SpecDocument.SpecError.of("pass_score", "pass_score 应为 0~100 的整数"));
            } else {
                doc.setPassScore((Integer) ps);
            }
        }

        // 根目录
        Object rootDir = root.get("root");
        if (rootDir != null) {
            String r = String.valueOf(rootDir);
            if (TRAVERSAL.matcher(r).find()) {
                doc.getErrors().add(SpecDocument.SpecError.of("root", "路径越界：" + r));
            } else {
                doc.setRoot(r);
            }
        }

        // 检查项
        Object checks = root.get("checks");
        if (!(checks instanceof List)) {
            doc.getErrors().add(SpecDocument.SpecError.of("checks", "checks 必填且为列表"));
            return doc;
        }

        List<?> list = (List<?>) checks;
        if (list.isEmpty()) {
            doc.getErrors().add(SpecDocument.SpecError.of("checks", "至少需要 1 条检查项"));
        }
        if (list.size() > 50) {
            doc.getErrors().add(SpecDocument.SpecError.of("checks", "检查项最多 50 条，当前 " + list.size()));
        }

        Set<String> seenKeys = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            Object item = list.get(i);
            String prefix = "checks[" + i + "]";
            if (!(item instanceof Map)) {
                doc.getErrors().add(SpecDocument.SpecError.of(prefix, "检查项必须是映射"));
                continue;
            }
            CheckSpec cs = parseOne((Map<?, ?>) item, prefix, i, doc);
            if (cs.getKey() != null) {
                if (seenKeys.contains(cs.getKey())) {
                    doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".key",
                            "key 重复：" + cs.getKey()));
                } else {
                    seenKeys.add(cs.getKey());
                }
            }
            doc.getChecks().add(cs);
        }

        // 通过率分母不能为 0
        long errorCount = doc.getChecks().stream()
                .filter(c -> "error".equals(c.getSeverity()))
                .count();
        if (errorCount == 0) {
            doc.getErrors().add(SpecDocument.SpecError.of("checks",
                    "至少要有 1 条 severity=error 的检查项，否则无法计算通过率"));
        }

        return doc;
    }

    private CheckSpec parseOne(Map<?, ?> m, String prefix, int index, SpecDocument doc) {
        CheckSpec cs = new CheckSpec();
        cs.setSortOrder(index);

        // key
        Object key = m.get("key");
        if (key == null) {
            doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".key", "key 必填"));
        } else {
            String k = String.valueOf(key);
            if (!KEY_PATTERN.matcher(k).matches()) {
                doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".key",
                        "key 格式不合法（小写字母开头，3~41 位小写字母/数字/下划线），当前：" + k));
            }
            cs.setKey(k);
        }

        // name
        Object name = m.get("name");
        if (name == null || String.valueOf(name).isBlank()) {
            doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".name", "name 必填"));
        } else {
            cs.setName(String.valueOf(name));
        }

        // type
        Object type = m.get("type");
        if (type == null) {
            doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".type", "type 必填"));
        } else if (!TYPES.contains(String.valueOf(type))) {
            doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".type",
                    "未知类型 '" + type + "'，可选值：" + String.join(" / ", TYPES)));
        } else {
            cs.setType(String.valueOf(type));
        }

        // severity
        Object sev = m.get("severity");
        if (sev != null) {
            if (!SEVERITIES.contains(String.valueOf(sev))) {
                doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".severity",
                        "severity 只能是 error / warn / info"));
            } else {
                cs.setSeverity(String.valueOf(sev));
            }
        }

        // timeout / hint / weight
        Object timeout = m.get("timeout");
        if (timeout != null) {
            if (!(timeout instanceof Integer) || (Integer) timeout <= 0) {
                doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".timeout", "timeout 为正整数（秒）"));
            } else {
                cs.setTimeout((Integer) timeout);
            }
        }
        Object hint = m.get("hint");
        if (hint != null) {
            cs.setHint(String.valueOf(hint));
        }
        Object weight = m.get("weight");
        if (weight instanceof Number) {
            cs.setWeight(((Number) weight).doubleValue());
        }

        // 按类型校验
        String t = cs.getType();
        if (t == null) {
            return cs;
        }
        switch (t) {
            case "command" -> parseCommand(m, prefix, cs, doc);
            case "file_exists", "file_absent", "file_contains", "file_regex",
                 "dir_exists", "dir_absent", "json_schema", "yaml_parse" -> parseFile(m, prefix, cs, doc, t);
            case "git" -> parseGit(m, prefix, cs, doc);
            default -> {
            }
        }
        return cs;
    }

    private void parseCommand(Map<?, ?> m, String prefix, CheckSpec cs, SpecDocument doc) {
        Object run = m.get("run");
        if (run == null || String.valueOf(run).isBlank()) {
            doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".run", "command 类型必须提供 run"));
            return;
        }
        String cmd = String.valueOf(run);
        cs.setRun(cmd);

        // 黑名单检查：逐个 token 比对
        List<String> tokens = tokenize(cmd);
        for (String tok : tokens) {
            String bare = tok.replaceAll("^[\"']|[\"']$", "").toLowerCase();
            if (CMD_BLACKLIST.contains(bare)) {
                doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".run",
                        "命令包含黑名单关键字 '" + bare + "'，出于安全考虑不允许执行"));
                break;
            }
        }
        // 裸解释器带 -c 也拒绝
        if (tokens.size() >= 2 && tokens.contains("-c")) {
            String first = tokens.get(0).toLowerCase();
            if (first.endsWith("python") || first.endsWith("python3") || first.endsWith("node")
                    || first.endsWith("perl") || first.endsWith("ruby")) {
                doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".run",
                        "不允许 " + first + " -c 形式执行任意代码"));
            }
        }

        Object cwd = m.get("cwd");
        if (cwd != null) {
            String c = String.valueOf(cwd);
            if (TRAVERSAL.matcher(c).find()) {
                doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".cwd", "路径越界：" + c));
            } else {
                cs.setCwd(c);
            }
        }

        Object expectExit = m.get("expect_exit");
        if (expectExit instanceof Integer) {
            cs.setExpectExit((Integer) expectExit);
        }
        Object expectOutput = m.get("expect_output");
        if (expectOutput != null) {
            String re = String.valueOf(expectOutput);
            try {
                Pattern.compile(re);
                cs.setExpectOutput(re);
            } catch (Exception e) {
                doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".expect_output",
                        "正则语法错误：" + firstLine(e.getMessage())));
            }
        }
        Object bg = m.get("background");
        if (bg instanceof Boolean) {
            cs.setBackground((Boolean) bg);
        }
    }

    private void parseFile(Map<?, ?> m, String prefix, CheckSpec cs, SpecDocument doc, String type) {
        Object path = m.get("path");
        if (path == null || String.valueOf(path).isBlank()) {
            doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".path", "path 必填"));
        } else {
            String p = String.valueOf(path);
            if (TRAVERSAL.matcher(p).find()) {
                doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".path",
                        "路径越界：'" + p + "' 不在提交包内"));
            } else {
                cs.setPath(p);
            }
        }

        Object patterns = m.get("patterns");
        if (patterns instanceof List) {
            List<String> ps = new ArrayList<>();
            for (Object o : (List<?>) patterns) {
                ps.add(String.valueOf(o));
            }
            cs.setPatterns(ps);
        }

        Object pattern = m.get("pattern");
        if (pattern != null) {
            String re = String.valueOf(pattern);
            if ("file_regex".equals(type)) {
                try {
                    Pattern.compile(re);
                } catch (Exception e) {
                    doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".pattern",
                            "正则语法错误：" + firstLine(e.getMessage())));
                }
            }
            cs.setPattern(re);
        }

        if ("file_contains".equals(type) && (cs.getPatterns() == null || cs.getPatterns().isEmpty())) {
            doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".patterns",
                    "file_contains 必须提供 patterns 列表"));
        }
        if ("file_regex".equals(type) && cs.getPattern() == null) {
            doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".pattern",
                    "file_regex 必须提供 pattern"));
        }

        Object minMatches = m.get("min_matches");
        if (minMatches instanceof Integer) {
            cs.setMinMatches((Integer) minMatches);
        }
        Object minCount = m.get("min_count");
        if (minCount instanceof Integer) {
            cs.setMinCount((Integer) minCount);
        }
        Object maxSizeKb = m.get("max_size_kb");
        if (maxSizeKb instanceof Integer) {
            cs.setMaxSizeKb((Integer) maxSizeKb);
        }
    }

    private void parseGit(Map<?, ?> m, String prefix, CheckSpec cs, SpecDocument doc) {
        Object minCommits = m.get("min_commits");
        if (minCommits != null) {
            if (!(minCommits instanceof Integer) || (Integer) minCommits < 0) {
                doc.getErrors().add(SpecDocument.SpecError.of(prefix + ".min_commits",
                        "min_commits 为非负整数"));
            } else {
                cs.setMinCommits((Integer) minCommits);
            }
        }
        Object requireMessage = m.get("require_message");
        if (requireMessage instanceof Boolean) {
            cs.setRequireMessage((Boolean) requireMessage);
        }
        Object noLarge = m.get("no_large_file_mb");
        if (noLarge instanceof Integer) {
            cs.setNoLargeFileMb((Integer) noLarge);
        }
    }

    /**
     * 命令切分：按空白切，保留引号内的整体。
     * public：CommandExecutor 也需要用它，保证解析与执行使用同一套切分规则。
     */
    public static List<String> tokenize(String cmd) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuote = false;
        char quoteChar = 0;
        for (char c : cmd.toCharArray()) {
            if (inQuote) {
                if (c == quoteChar) {
                    inQuote = false;
                } else {
                    cur.append(c);
                }
            } else if (c == '"' || c == '\'') {
                inQuote = true;
                quoteChar = c;
            } else if (Character.isWhitespace(c)) {
                if (cur.length() > 0) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
            } else {
                cur.append(c);
            }
        }
        if (cur.length() > 0) {
            out.add(cur.toString());
        }
        return out;
    }

    private static String firstLine(String s) {
        if (s == null) {
            return "";
        }
        int idx = s.indexOf('\n');
        return idx < 0 ? s : s.substring(0, idx);
    }

    /**
     * 供在线校验接口使用：返回结构化错误列表。
     */
    public Map<String, Object> validateToMap(String yamlContent) {
        SpecDocument doc = parse(yamlContent);
        List<Map<String, Object>> errors = new ArrayList<>();
        for (SpecDocument.SpecError e : doc.getErrors()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("line", e.getLine());
            m.put("field", e.getField());
            m.put("message", e.getMessage());
            errors.add(m);
        }
        for (CheckSpec cs : doc.getChecks()) {
            for (String err : cs.getErrors()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("line", 0);
                m.put("field", "checks." + cs.getKey());
                m.put("message", err);
                errors.add(m);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("valid", errors.isEmpty());
        out.put("errors", errors);
        out.put("checkCount", doc.getChecks().size());
        return out;
    }
}
