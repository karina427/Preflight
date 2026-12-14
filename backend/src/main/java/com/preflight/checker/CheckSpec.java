package com.preflight.checker;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 清单解析结果：一条检查项的可执行描述。
 * 由 SpecParser 从 YAML 解析而来，Checker 据此执行。
 */
@Data
public class CheckSpec {

    private String key;
    private String name;
    private String type;
    private String severity = "error";
    private Integer timeout;
    private String hint;
    private Double weight = 1.0;
    private int sortOrder;

    // command
    private String run;
    private String cwd;
    private Integer expectExit;
    private String expectOutput;
    private Boolean background;

    // file / dir
    private String path;
    private List<String> patterns;
    private String pattern;
    private Integer minMatches;
    private Integer minCount;
    private Integer maxSizeKb;

    // git
    private Integer minCommits;
    private Boolean requireMessage;
    private Integer noLargeFileMb;

    // json/yaml
    private List<String> requiredKeys;

    // 校验错误（解析阶段产生，不为空则该条不可执行）
    private List<String> errors = new ArrayList<>();

    public boolean isValid() {
        return errors.isEmpty();
    }
}
