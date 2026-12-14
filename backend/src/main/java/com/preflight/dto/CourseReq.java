package com.preflight.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 建课程 / 改课程请求。
 */
@Data
public class CourseReq {

    @NotBlank(message = "课程名不能为空")
    @Size(max = 80)
    private String name;

    @NotBlank(message = "学期不能为空")
    @Size(max = 20)
    private String term;

    @Size(max = 500)
    private String description;

    private Boolean archived;
}
