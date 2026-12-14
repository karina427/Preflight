package com.preflight.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 凭课程码加入。
 */
@Data
public class JoinCourseReq {

    @NotBlank(message = "课程码不能为空")
    @Pattern(regexp = "^[A-Z0-9]{6}$", message = "课程码为 6 位大写字母或数字")
    private String code;
}
