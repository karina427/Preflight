package com.preflight.mapper;

import com.preflight.entity.CheckRun;
import com.preflight.entity.CheckResult;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface CheckRunMapper {
    CheckRun findBySubmissionId(@Param("submissionId") Long submissionId);

    int insert(CheckRun run);

    int updateProgress(@Param("id") Long id,
                       @Param("finishedChecks") int finishedChecks,
                       @Param("currentCheck") String currentCheck);

    int updateStarted(@Param("id") Long id,
                      @Param("status") String status,
                      @Param("at") LocalDateTime at);

    int updateFinished(@Param("id") Long id,
                       @Param("status") String status,
                       @Param("at") LocalDateTime at);

    int insertResult(CheckResult result);

    List<CheckResult> findResults(@Param("runId") Long runId);

    CheckResult findResultById(@Param("id") Long id);

    int deleteResults(@Param("runId") Long runId);
}
