package com.preflight.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 发布清单 / 校验清单请求。
 */
@Data
public class SpecReq {

    @NotBlank(message = "YAML 内容不能为空")
    private String yamlContent;
}
