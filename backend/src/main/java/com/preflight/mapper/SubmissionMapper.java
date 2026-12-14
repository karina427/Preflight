package com.preflight.mapper;

import com.preflight.entity.Submission;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface SubmissionMapper {
    Submission findById(@Param("id") Long id);

    List<Submission> findByAssignmentAndStudent(@Param("assignmentId") Long assignmentId,
                                                @Param("studentId") Long studentId);

    int insert(Submission submission);

    int updateStatus(@Param("id") Long id,
                     @Param("status") String status,
                     @Param("errorMessage") String errorMessage);

    int updateStarted(@Param("id") Long id, @Param("at") LocalDateTime at);

    int updateFinished(@Param("id") Long id,
                       @Param("status") String status,
                       @Param("score") java.math.BigDecimal score,
                       @Param("passedCount") int passedCount,
                       @Param("errorTotal") int errorTotal,
                       @Param("at") LocalDateTime at);

    /** 教师端列表：每位学生取最新一次提交 */
    List<Map<String, Object>> listLatestByAssignment(@Param("assignmentId") Long assignmentId,
                                                     @Param("status") String status,
                                                     @Param("offset") int offset,
                                                     @Param("size") int size);

    int countLatestByAssignment(@Param("assignmentId") Long assignmentId,
                                @Param("status") String status);

    /** 每位学生的最新一次已完成提交（统计用） */
    List<Submission> findLatestDoneByAssignment(@Param("assignmentId") Long assignmentId);

    int countByAssignmentAndStudent(@Param("assignmentId") Long assignmentId,
                                    @Param("studentId") Long studentId);

    Submission findLatestDone(@Param("assignmentId") Long assignmentId,
                             @Param("studentId") Long studentId);

    LocalDateTime lastSubmitTime(@Param("assignmentId") Long assignmentId,
                                 @Param("studentId") Long studentId);

    /** 服务重启后恢复：未完成的提交 */
    List<Submission> findUnfinished();
}
