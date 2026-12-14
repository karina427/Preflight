package com.preflight.service;

import com.preflight.common.BizException;
import com.preflight.common.CodeGenerator;
import com.preflight.common.PageResult;
import com.preflight.common.UserContext;
import com.preflight.dto.CourseReq;
import com.preflight.entity.Course;
import com.preflight.mapper.CourseMapper;
import com.preflight.mapper.CourseMemberMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 课程与成员。
 */
@Service
@RequiredArgsConstructor
public class CourseService {

    private final CourseMapper courseMapper;
    private final CourseMemberMapper memberMapper;

    public List<Map<String, Object>> listMine() {
        Long uid = UserContext.id();
        List<Course> courses = UserContext.isTeacher()
                ? courseMapper.findByTeacher(uid)
                : courseMapper.findByStudent(uid);

        List<Map<String, Object>> out = new ArrayList<>();
        for (Course c : courses) {
            out.add(toMap(c, true));
        }
        return out;
    }

    @Transactional
    public Map<String, Object> create(CourseReq req) {
        UserContext.requireTeacher();
        Course c = new Course();
        c.setTeacherId(UserContext.id());
        c.setName(req.getName());
        c.setTerm(req.getTerm());
        c.setDescription(req.getDescription());
        c.setCode(uniqueCode());
        courseMapper.insert(c);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", c.getId());
        out.put("code", c.getCode());
        return out;
    }

    public Map<String, Object> detail(Long courseId) {
        Course c = requireAccessible(courseId);
        Map<String, Object> out = toMap(c, true);
        out.put("ownerName", ownerName(c));
        return out;
    }

    @Transactional
    public void update(Long courseId, CourseReq req) {
        Course c = requireOwned(courseId);
        Course upd = new Course();
        upd.setId(c.getId());
        upd.setName(req.getName());
        upd.setTerm(req.getTerm());
        upd.setDescription(req.getDescription());
        upd.setArchived(req.getArchived());
        courseMapper.update(upd);
    }

    @Transactional
    public Map<String, Object> join(String code) {
        Course c = courseMapper.findByCode(code.trim().toUpperCase());
        if (c == null) {
            throw BizException.of("课程码不存在，请核对后重试");
        }
        if (Boolean.TRUE.equals(c.getArchived())) {
            throw BizException.of("该课程已归档，无法加入");
        }
        Long uid = UserContext.id();
        boolean already = memberMapper.countByCourseAndUser(c.getId(), uid) > 0;
        if (!already) {
            memberMapper.insertIfAbsent(c.getId(), uid);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("courseId", c.getId());
        out.put("name", c.getName());
        out.put("alreadyJoined", already);
        return out;
    }

    public PageResult<Map<String, Object>> members(Long courseId, int page, int size) {
        requireOwned(courseId);
        int offset = (Math.max(page, 1) - 1) * size;
        List<Map<String, Object>> list = memberMapper.listMembers(courseId, offset, size);
        int total = memberMapper.countMembers(courseId);
        return PageResult.of(list, total, page, size);
    }

    /** 校验课程归属：教师必须是创建者，学生必须是成员 */
    public Course requireAccessible(Long courseId) {
        Course c = courseMapper.findById(courseId);
        if (c == null) {
            throw BizException.notFound("课程");
        }
        Long uid = UserContext.id();
        if (UserContext.isTeacher()) {
            if (!c.getTeacherId().equals(uid)) {
                throw BizException.forbidden("无权访问该课程");
            }
        } else {
            if (memberMapper.countByCourseAndUser(courseId, uid) == 0) {
                throw BizException.forbidden("你不在该课程中");
            }
        }
        return c;
    }

    /** 仅课程创建者（教师本人）可用 */
    public Course requireOwned(Long courseId) {
        UserContext.requireTeacher();
        Course c = courseMapper.findById(courseId);
        if (c == null) {
            throw BizException.notFound("课程");
        }
        if (!c.getTeacherId().equals(UserContext.id())) {
            throw BizException.forbidden("只有课程创建者可以执行该操作");
        }
        return c;
    }

    private String uniqueCode() {
        for (int i = 0; i < 20; i++) {
            String code = CodeGenerator.courseCode();
            if (courseMapper.findByCode(code) == null) {
                return code;
            }
        }
        throw BizException.of("课程码生成失败，请重试");
    }

    private String ownerName(Course c) {
        return "";
    }

    private Map<String, Object> toMap(Course c, boolean withCounts) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("name", c.getName());
        m.put("term", c.getTerm());
        m.put("description", c.getDescription());
        m.put("code", c.getCode());
        m.put("archived", c.getArchived());
        m.put("createdAt", c.getCreatedAt());
        m.put("role", UserContext.isTeacher() ? "TEACHER" : "STUDENT");
        if (withCounts) {
            m.put("assignmentCount", courseMapper.countAssignments(c.getId()));
            m.put("memberCount", courseMapper.countMembers(c.getId()));
        }
        return m;
    }
}
