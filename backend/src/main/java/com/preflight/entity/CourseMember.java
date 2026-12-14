package com.preflight.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 课程成员。
 */
@Data
public class CourseMember {
    private Long id;
    private Long courseId;
    private Long userId;
    private LocalDateTime joinedAt;
}
