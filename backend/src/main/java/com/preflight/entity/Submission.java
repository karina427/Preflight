package com.preflight.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 提交。
 */
@Data
public class Submission {
    private Long id;
    private Long assignmentId;
    private Long studentId;
    private Long specId;
    private String filePath;
    private Long fileSize;
    private String fileSha256;
    private String status;
    private java.math.BigDecimal score;
    private Integer passedCount;
    private Integer errorTotal;
    private String errorMessage;
    private LocalDateTime submittedAt;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
}
