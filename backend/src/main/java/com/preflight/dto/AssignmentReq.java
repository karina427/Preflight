package com.preflight.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 建作业 / 改作业请求。
 */
@Data
public class AssignmentReq {

    @NotBlank(message = "标题不能为空")
    @Size(max = 120)
    private String title;

    @Size(max = 2000)
    private String description;

    private LocalDateTime dueAt;

    private Boolean allowLate;

    @Min(value = 1, message = "大小上限至少 1MB")
    private Integer maxSizeMb;
}
