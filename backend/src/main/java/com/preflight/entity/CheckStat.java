package com.preflight.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 检查项聚合统计，教师端分布图的数据源。
 */
@Data
public class CheckStat {
    private Long id;
    private Long assignmentId;
    private String checkKey;
    private String checkName;
    private Integer passCount;
    private Integer failCount;
    private Integer warnCount;
    private Integer skipCount;
    private Long totalDurationMs;
    private LocalDateTime lastComputedAt;
}
