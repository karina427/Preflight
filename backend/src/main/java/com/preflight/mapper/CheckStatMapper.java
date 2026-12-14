package com.preflight.mapper;

import com.preflight.entity.CheckStat;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface CheckStatMapper {
    List<CheckStat> findByAssignment(@Param("assignmentId") Long assignmentId);

    /** 增量累加：每次提交完成后调用 */
    int upsertIncrement(@Param("assignmentId") Long assignmentId,
                        @Param("checkKey") String checkKey,
                        @Param("checkName") String checkName,
                        @Param("passInc") int passInc,
                        @Param("failInc") int failInc,
                        @Param("warnInc") int warnInc,
                        @Param("skipInc") int skipInc,
                        @Param("durationMs") long durationMs);

    /** 全量重建某个作业的统计（regrade 后使用） */
    int deleteByAssignment(@Param("assignmentId") Long assignmentId);
}
