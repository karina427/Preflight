package com.preflight.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 一次检查运行。
 */
@Data
public class CheckRun {
    private Long id;
    private Long submissionId;
    private Long specId;
    private String status;
    private Integer totalChecks;
    private Integer finishedChecks;
    private String currentCheck;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
}
