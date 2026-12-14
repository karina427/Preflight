package com.preflight.service;

import com.preflight.common.BizException;
import com.preflight.entity.Assignment;
import com.preflight.entity.CheckResult;
import com.preflight.entity.CheckRun;
import com.preflight.entity.CheckStat;
import com.preflight.entity.Course;
import com.preflight.entity.Spec;
import com.preflight.entity.Submission;
import com.preflight.entity.User;
import com.preflight.mapper.CheckRunMapper;
import com.preflight.mapper.CheckStatMapper;
import com.preflight.mapper.CourseMapper;
import com.preflight.mapper.CourseMemberMapper;
import com.preflight.mapper.SpecMapper;
import com.preflight.mapper.SubmissionMapper;
import com.preflight.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 教师端统计：全班失败分布、最卡检查项、未提交名单。
 *
 * 数据来源 pf_check_stat（增量聚合），查询是 O(检查项数)，与班级规模无关。
 */
@Service
@RequiredArgsConstructor
public class StatsService {

    private final CheckStatMapper checkStatMapper;
    private final SubmissionMapper submissionMapper;
    private final CourseMemberMapper memberMapper;
    private final CourseMapper courseMapper;
    private final UserMapper userMapper;
    private final CheckRunMapper checkRunMapper;
    private final SpecMapper specMapper;
    private final AssignmentService assignmentService;

    /**
     * 从清单 YAML 里读取 pass_score，读不到返回 0。
     */
    private int parsePassScore(String yaml) {
        if (yaml == null) {
            return 0;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^\\s*pass_score\\s*:\\s*(\\d{1,3})\\s*$", java.util.regex.Pattern.MULTILINE)
                .matcher(yaml);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    public Map<String, Object> assignmentStats(Long assignmentId) {
        Assignment a = assignmentService.requireAccessible(assignmentId);
        assignmentService.requireTeacherOwner(a);

        Course course = courseMapper.findById(a.getCourseId());
        List<User> students = userMapper.findStudentsByCourse(a.getCourseId());
        List<Submission> latestDone = submissionMapper.findLatestDoneByAssignment(assignmentId);

        // 达标线优先取清单里的 pass_score，没有则用 80
        int passScore = 80;
        if (a.getCurrentSpecId() != null) {
            Spec cur = specMapper.findById(a.getCurrentSpecId());
            if (cur != null) {
                int fromSpec = parsePassScore(cur.getYamlContent());
                if (fromSpec > 0) {
                    passScore = fromSpec;
                }
            }
        }

        // 已提交的学生 id 集合
        Set<Long> submittedIds = new LinkedHashSet<>();
        double scoreSum = 0;
        int passCount = 0;

        for (Submission s : latestDone) {
            submittedIds.add(s.getStudentId());
            if (s.getScore() != null) {
                scoreSum += s.getScore().doubleValue();
                if (s.getScore().doubleValue() >= passScore) {
                    passCount++;
                }
            }
        }

        // 未提交名单
        List<Map<String, Object>> notSubmitted = new ArrayList<>();
        for (User u : students) {
            if (!submittedIds.contains(u.getId())) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("studentNo", u.getStudentNo());
                m.put("name", u.getName());
                notSubmitted.add(m);
            }
        }

        // 检查项分布
        List<CheckStat> stats = checkStatMapper.findByAssignment(assignmentId);
        List<Map<String, Object>> checkStats = new ArrayList<>();
        for (CheckStat cs : stats) {
            int denom = cs.getPassCount() + cs.getFailCount() + cs.getWarnCount();
            double failRate = denom == 0 ? 0 : cs.getFailCount() * 100.0 / denom;

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", cs.getCheckKey());
            m.put("name", cs.getCheckName());
            m.put("passCount", cs.getPassCount());
            m.put("failCount", cs.getFailCount());
            m.put("warnCount", cs.getWarnCount());
            m.put("skipCount", cs.getSkipCount());
            m.put("failRate", Math.round(failRate * 10) / 10.0);
            long totalDur = cs.getTotalDurationMs() == null ? 0 : cs.getTotalDurationMs();
            int durDenom = Math.max(1, cs.getPassCount() + cs.getFailCount() + cs.getWarnCount());
            m.put("avgDurationMs", totalDur / durDenom);
            checkStats.add(m);
        }
        checkStats.sort(Comparator.comparingInt(x -> -(int) x.get("failCount")));

        // 最卡检查项 TOP3
        List<Map<String, Object>> topBlockers = new ArrayList<>();
        for (int i = 0; i < Math.min(3, checkStats.size()); i++) {
            Map<String, Object> c = checkStats.get(i);
            if ((int) c.get("failCount") > 0) {
                topBlockers.add(c);
            }
        }

        double avgScore = latestDone.isEmpty() ? 0
                : Math.round(scoreSum / latestDone.size() * 10) / 10.0;
        double passRate = latestDone.isEmpty() ? 0
                : Math.round(passCount * 1000.0 / latestDone.size()) / 10.0;

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("courseName", course == null ? "" : course.getName());
        out.put("assignmentTitle", a.getTitle());
        out.put("totalStudents", students.size());
        out.put("submittedCount", latestDone.size());
        out.put("notSubmitted", notSubmitted);
        out.put("avgScore", avgScore);
        out.put("passRate", passRate);
        out.put("checkStats", checkStats);
        out.put("topBlockers", topBlockers);
        // 教学建议：直接用数据说话
        out.put("teachingHint", buildTeachingHint(topBlockers, notSubmitted.size(), students.size()));
        return out;
    }

    private String buildTeachingHint(List<Map<String, Object>> blockers, int notSubmitted, int totalStudents) {
        if (blockers.isEmpty()) {
            return "本次全班各项检查均无明显卡点，可以按计划推进新内容。";
        }
        Map<String, Object> top = blockers.get(0);
        return "全班 " + totalStudents + " 人中 " + notSubmitted + " 人未提交；卡点最严重的是「"
                + top.get("name") + "」，" + top.get("failCount") + " 人未通过（失败率 "
                + top.get("failRate") + "%）。建议下节课先花 10 分钟统一讲这一项。";
    }

    /**
     * 单条失败解释（AI 可用则调 AI，否则走内置规则表）。
     */
    public Map<String, Object> explain(Long checkResultId) {
        CheckResult r = checkRunMapper.findResultById(checkResultId);
        if (r == null) {
            throw BizException.notFound("检查结果");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        List<String> advice = RuleAdvice.forCheck(r.getCheckKey(), r.getStatus(), r.getHint(), r.getOutputSummary());
        out.put("advice", advice);
        out.put("mode", "rule");
        out.put("checkName", r.getCheckName());
        out.put("status", r.getStatus());
        return out;
    }

    /**
     * 课后复习建议。
     */
    public Map<String, Object> report(Long assignmentId) {
        Map<String, Object> st = assignmentStats(assignmentId);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> blockers = (List<Map<String, Object>>) st.get("topBlockers");

        List<Map<String, Object>> focus = new ArrayList<>();
        int idx = 1;
        for (Map<String, Object> b : blockers) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("title", b.get("name"));
            m.put("evidence", b.get("failCount") + " 人未通过，失败率 " + b.get("failRate") + "%");
            m.put("suggestion", "准备一个最小可复现例子，现场演示正确与错误两种写法");
            m.put("order", idx++);
            focus.add(m);
        }
        if (focus.isEmpty()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("title", "无显著卡点");
            m.put("evidence", "全班各项检查失败率均较低");
            m.put("suggestion", "可以进入下一阶段内容，或补充能力提升型练习");
            focus.add(m);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("summary", st.get("teachingHint"));
        out.put("focusPoints", focus);
        out.put("mode", "rule");
        out.put("submittedCount", st.get("submittedCount"));
        out.put("notSubmittedCount", ((List<?>) st.get("notSubmitted")).size());
        return out;
    }

    /**
     * 内置规则建议表。AI 不可用时的降级依据（见清单规范第 7 节）。
     */
    static final class RuleAdvice {

        private RuleAdvice() {
        }

        static List<String> forCheck(String key, String status, String hint, String output) {
            List<String> out = new ArrayList<>();
            if (!"fail".equals(status)) {
                out.add("该项已通过，无需修复。");
                return out;
            }
            if (hint != null && !hint.isBlank()) {
                out.add(hint);
            }
            String k = key == null ? "" : key.toLowerCase();
            if (k.contains("compile") || k.contains("build")) {
                out.add("先看输出里第一条 ERROR，通常是 JDK 版本或依赖坐标问题。");
                out.add("确认 pom.xml 的 maven.compiler.release 与实际 JDK 一致。");
                out.add("若报找不到符号，检查包名是否与实际目录层级一致。");
            } else if (k.contains("boot") || k.contains("start") || k.contains("run")) {
                out.add("看日志最后 20 行的 Caused by，那里才是真正原因。");
                out.add("端口占用先用 netstat -ano | findstr :8080 查进程并结束。");
                out.add("启动类必须位于所有业务包的最外层父包下。");
            } else if (k.contains("mysql") || k.contains("datasource") || k.contains("sql")) {
                out.add("检查 application.yml 里 url / username / password 三项。");
                out.add("确认数据库已创建，且建表脚本已执行过。");
            } else if (k.contains("readme")) {
                out.add("补一段启动步骤：环境要求 → 安装依赖 → 启动命令 → 访问地址。");
            } else if (k.contains("node_modules") || k.contains("dist")) {
                out.add("把 node_modules / dist / target 加入 .gitignore，仓库只留源码。");
            } else if (k.contains("git")) {
                out.add("养成小步提交习惯，提交信息写清\"做了什么\"。");
            } else {
                out.add("对照清单要求逐条核对该项内容是否已提交。");
            }
            return out;
        }
    }
}
