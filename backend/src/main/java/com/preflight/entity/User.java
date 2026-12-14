package com.preflight.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户。
 */
@Data
public class User {
    private Long id;
    private String email;
    private String passwordHash;
    private String name;
    private String role;
    private String studentNo;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
