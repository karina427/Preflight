package com.preflight.checker;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * YAML 清单解析后的整体结构。
 */
@Data
public class SpecDocument {

    private String spec;
    private Integer version;
    private String name;
    private Integer passScore = 80;
    private String root = ".";
    private List<CheckSpec> checks = new ArrayList<>();
    private List<SpecError> errors = new ArrayList<>();

    public boolean isValid() {
        return errors.isEmpty() && checks.stream().allMatch(CheckSpec::isValid);
    }

    /**
     * 校验错误项，带行号字段（尽力而为，SnakeYAML 不提供精确行号时给 0）。
     */
    @Data
    public static class SpecError {
        private int line;
        private String field;
        private String message;

        public static SpecError of(String field, String message) {
            SpecError e = new SpecError();
            e.line = 0;
            e.field = field;
            e.message = message;
            return e;
        }

        public static SpecError of(int line, String field, String message) {
            SpecError e = of(field, message);
            e.line = line;
            return e;
        }
    }
}
