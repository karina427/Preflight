package com.preflight.mapper;

import com.preflight.entity.CourseMember;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface CourseMemberMapper {
    int insertIfAbsent(@Param("courseId") Long courseId, @Param("userId") Long userId);

    int countByCourseAndUser(@Param("courseId") Long courseId, @Param("userId") Long userId);

    List<Map<String, Object>> listMembers(@Param("courseId") Long courseId,
                                          @Param("offset") int offset,
                                          @Param("size") int size);

    int countMembers(@Param("courseId") Long courseId);

    List<CourseMember> findByCourse(@Param("courseId") Long courseId);
}
