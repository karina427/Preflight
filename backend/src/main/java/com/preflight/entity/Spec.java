package com.preflight.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 验收清单版本。
 */
@Data
public class Spec {
    private Long id;
    private Long assignmentId;
    private Integer version;
    private String yamlContent;
    private String parsedJson;
    private Integer checkCount;
    private Long publishedBy;
    private LocalDateTime publishedAt;
}
