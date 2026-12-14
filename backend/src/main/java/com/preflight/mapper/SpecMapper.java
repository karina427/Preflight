package com.preflight.mapper;

import com.preflight.entity.Spec;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SpecMapper {
    Spec findById(@Param("id") Long id);

    List<Spec> findByAssignment(@Param("assignmentId") Long assignmentId);

    Integer maxVersion(@Param("assignmentId") Long assignmentId);

    int insert(Spec spec);
}
