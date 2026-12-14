package com.preflight.mapper;

import com.preflight.entity.Assignment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AssignmentMapper {
    Assignment findById(@Param("id") Long id);

    List<Assignment> findByCourse(@Param("courseId") Long courseId);

    int insert(Assignment assignment);

    int update(Assignment assignment);

    int updateCurrentSpec(@Param("id") Long id, @Param("specId") Long specId);
}
