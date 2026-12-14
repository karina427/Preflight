package com.preflight.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 作业。
 */
@Data
public class Assignment {
    private Long id;
    private Long courseId;
    private String title;
    private String description;
    private LocalDateTime dueAt;
    private Boolean allowLate;
    private Integer maxSizeMb;
    private Long currentSpecId;
    private LocalDateTime createdAt;
}
