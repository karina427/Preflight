package com.preflight.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 单条检查结果。
 */
@Data
public class CheckResult {
    private Long id;
    private Long runId;
    private String checkKey;
    private String checkName;
    private String checkType;
    private String severity;
    private String status;
    private Integer durationMs;
    private String outputSummary;
    private String hint;
    private Integer sortOrder;
    private LocalDateTime createdAt;
}
