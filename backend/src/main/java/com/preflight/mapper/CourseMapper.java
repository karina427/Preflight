package com.preflight.mapper;

import com.preflight.entity.Course;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface CourseMapper {
    Course findById(@Param("id") Long id);

    Course findByCode(@Param("code") String code);

    List<Course> findByTeacher(@Param("teacherId") Long teacherId);

    List<Course> findByStudent(@Param("studentId") Long studentId);

    int insert(Course course);

    int update(Course course);

    int countAssignments(@Param("courseId") Long courseId);

    int countMembers(@Param("courseId") Long courseId);
}
