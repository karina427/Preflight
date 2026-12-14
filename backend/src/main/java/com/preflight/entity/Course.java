package com.preflight.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 课程。
 */
@Data
public class Course {
    private Long id;
    private Long teacherId;
    private String name;
    private String term;
    private String description;
    private String code;
    private Boolean archived;
    private LocalDateTime createdAt;
}
