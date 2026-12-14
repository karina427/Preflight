package com.preflight.service;

import com.preflight.checker.SpecDocument;
import com.preflight.checker.SpecParser;
import com.preflight.common.BizException;
import com.preflight.common.UserContext;
import com.preflight.dto.AssignmentReq;
import com.preflight.entity.Assignment;
import com.preflight.entity.Course;
import com.preflight.entity.Spec;
import com.preflight.entity.Submission;
import com.preflight.mapper.AssignmentMapper;
import com.preflight.mapper.SpecMapper;
import com.preflight.mapper.SubmissionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 作业与清单。
 */
@Service
@RequiredArgsConstructor
public class AssignmentService {

    private final AssignmentMapper assignmentMapper;
    private final SpecMapper specMapper;
    private final SubmissionMapper submissionMapper;
    private final SpecParser specParser;
    private final CourseService courseService;

    public List<Map<String, Object>> listByCourse(Long courseId) {
        courseService.requireAccessible(courseId);
        List<Assignment> list = assignmentMapper.findByCourse(courseId);
        Long uid = UserContext.id();
        boolean teacher = UserContext.isTeacher();

        List<Map<String, Object>> out = new ArrayList<>();
        for (Assignment a : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.getId());
            m.put("title", a.getTitle());
            m.put("dueAt", a.getDueAt());
            m.put("allowLate", a.getAllowLate());
            m.put("maxSizeMb", a.getMaxSizeMb());
            m.put("currentSpecId", a.getCurrentSpecId());

            Spec cur = a.getCurrentSpecId() == null ? null : specMapper.findById(a.getCurrentSpecId());
            m.put("currentSpecVersion", cur == null ? null : cur.getVersion());

            if (!teacher) {
                Submission latest = submissionMapper.findLatestDone(a.getId(), uid);
                m.put("myScore", latest == null ? null : latest.getScore());
                m.put("myStatus", latest == null ? "NOT_SUBMITTED" : latest.getStatus());
                m.put("mySubmitCount", submissionMapper.countByAssignmentAndStudent(a.getId(), uid));
            } else {
                m.put("submitCount", submissionMapper.countLatestByAssignment(a.getId(), null));
            }
            out.add(m);
        }
        return out;
    }

    @Transactional
    public Map<String, Object> create(Long courseId, AssignmentReq req) {
        courseService.requireOwned(courseId);

        Assignment a = new Assignment();
        a.setCourseId(courseId);
        a.setTitle(req.getTitle());
        a.setDescription(req.getDescription());
        a.setDueAt(req.getDueAt());
        a.setAllowLate(req.getAllowLate() == null ? Boolean.TRUE : req.getAllowLate());
        a.setMaxSizeMb(req.getMaxSizeMb() == null ? 20 : req.getMaxSizeMb());
        assignmentMapper.insert(a);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", a.getId());
        return out;
    }

    public Map<String, Object> detail(Long assignmentId) {
        Assignment a = requireAccessible(assignmentId);
        Long uid = UserContext.id();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", a.getId());
        out.put("courseId", a.getCourseId());
        out.put("title", a.getTitle());
        out.put("description", a.getDescription());
        out.put("dueAt", a.getDueAt());
        out.put("allowLate", a.getAllowLate());
        out.put("maxSizeMb", a.getMaxSizeMb());

        if (a.getCurrentSpecId() != null) {
            Spec sp = specMapper.findById(a.getCurrentSpecId());
            if (sp != null) {
                Map<String, Object> specMap = new LinkedHashMap<>();
                specMap.put("id", sp.getId());
                specMap.put("version", sp.getVersion());
                specMap.put("publishedAt", sp.getPublishedAt());
                specMap.put("checkCount", sp.getCheckCount());
                out.put("currentSpec", specMap);
            }
        }

        if (!UserContext.isTeacher()) {
            Submission latest = submissionMapper.findLatestDone(a.getId(), uid);
            if (latest != null) {
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("id", latest.getId());
                s.put("score", latest.getScore());
                s.put("status", latest.getStatus());
                s.put("submittedAt", latest.getSubmittedAt());
                out.put("myLatestSubmission", s);
            }
        }
        return out;
    }

    @Transactional
    public void update(Long assignmentId, AssignmentReq req) {
        Assignment a = requireAccessible(assignmentId);
        requireTeacherOwner(a);

        Assignment upd = new Assignment();
        upd.setId(a.getId());
        upd.setTitle(req.getTitle());
        upd.setDescription(req.getDescription());
        upd.setDueAt(req.getDueAt());
        upd.setAllowLate(req.getAllowLate());
        upd.setMaxSizeMb(req.getMaxSizeMb());
        assignmentMapper.update(upd);
    }

    /**
     * 发布清单：解析校验 → 版本号自增 → 设为当前生效。
     */
    @Transactional
    public Map<String, Object> publishSpec(Long assignmentId, String yamlContent) {
        Assignment a = requireAccessible(assignmentId);
        requireTeacherOwner(a);

        SpecDocument doc = specParser.parse(yamlContent);
        if (!doc.isValid()) {
            StringBuilder sb = new StringBuilder("清单校验失败：");
            doc.getErrors().forEach(e -> sb.append("\n- ").append(e.getField()).append(": ").append(e.getMessage()));
            doc.getChecks().forEach(c -> c.getErrors().forEach(err ->
                    sb.append("\n- ").append(c.getKey()).append(": ").append(err)));
            throw BizException.of(sb.toString());
        }

        Integer maxVer = specMapper.maxVersion(assignmentId);
        int nextVer = (maxVer == null ? 0 : maxVer) + 1;

        Spec sp = new Spec();
        sp.setAssignmentId(assignmentId);
        sp.setVersion(nextVer);
        sp.setYamlContent(yamlContent);
        sp.setParsedJson(toJsonArray(doc));
        sp.setCheckCount(doc.getChecks().size());
        sp.setPublishedBy(UserContext.id());
        specMapper.insert(sp);

        assignmentMapper.updateCurrentSpec(assignmentId, sp.getId());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("specId", sp.getId());
        out.put("version", nextVer);
        out.put("checkCount", doc.getChecks().size());
        return out;
    }

    public List<Map<String, Object>> listSpecs(Long assignmentId) {
        requireAccessible(assignmentId);
        List<Spec> specs = specMapper.findByAssignment(assignmentId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Spec s : specs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("version", s.getVersion());
            m.put("publishedAt", s.getPublishedAt());
            m.put("checkCount", s.getCheckCount());
            m.put("publishedBy", s.getPublishedBy());
            out.add(m);
        }
        return out;
    }

    public Map<String, Object> specDetail(Long specId) {
        Spec sp = specMapper.findById(specId);
        if (sp == null) {
            throw BizException.notFound("清单");
        }
        Assignment a = requireAccessible(sp.getAssignmentId());

        // 学生只能看当前生效版本
        if (!UserContext.isTeacher() && !sp.getId().equals(a.getCurrentSpecId())) {
            throw BizException.forbidden("只能查看当前生效的清单版本");
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", sp.getId());
        out.put("version", sp.getVersion());
        out.put("yamlContent", sp.getYamlContent());
        out.put("checkCount", sp.getCheckCount());
        out.put("publishedAt", sp.getPublishedAt());

        SpecDocument doc = specParser.parse(sp.getYamlContent());
        List<Map<String, Object>> checks = new ArrayList<>();
        for (var cs : doc.getChecks()) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("key", cs.getKey());
            c.put("name", cs.getName());
            c.put("type", cs.getType());
            c.put("severity", cs.getSeverity());
            checks.add(c);
        }
        Map<String, Object> parsed = new LinkedHashMap<>();
        parsed.put("name", doc.getName());
        parsed.put("passScore", doc.getPassScore());
        parsed.put("checks", checks);
        out.put("parsed", parsed);
        return out;
    }

    public Assignment requireAccessible(Long assignmentId) {
        Assignment a = assignmentMapper.findById(assignmentId);
        if (a == null) {
            throw BizException.notFound("作业");
        }
        courseService.requireAccessible(a.getCourseId());
        return a;
    }

    public void requireTeacherOwner(Assignment a) {
        Course c = courseService.requireOwned(a.getCourseId());
        if (c == null) {
            throw BizException.forbidden("无权操作");
        }
    }

    /** 把解析后的检查项存成 JSON，执行时直接读 */
    private String toJsonArray(SpecDocument doc) {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (var cs : doc.getChecks()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append("{\"key\":\"").append(esc(cs.getKey()))
                    .append("\",\"name\":\"").append(esc(cs.getName()))
                    .append("\",\"type\":\"").append(esc(cs.getType()))
                    .append("\",\"severity\":\"").append(esc(cs.getSeverity()))
                    .append("\"}");
        }
        return sb.append(']').toString();
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
