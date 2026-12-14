package com.preflight.checker;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 单条检查的执行结果。
 */
@Data
@AllArgsConstructor
public class CheckOutcome {

    /** pass / fail / warn / skipped */
    private String status;
    private int durationMs;
    private String outputSummary;
    private String hint;

    public static CheckOutcome pass(int ms, String output) {
        return new CheckOutcome("pass", ms, truncate(output), null);
    }

    public static CheckOutcome fail(int ms, String output, String hint) {
        return new CheckOutcome("fail", ms, truncate(output), hint);
    }

    public static CheckOutcome warn(int ms, String output, String hint) {
        return new CheckOutcome("warn", ms, truncate(output), hint);
    }

    public static CheckOutcome skipped(String reason) {
        return new CheckOutcome("skipped", 0, reason, null);
    }

    private static String truncate(String s) {
        if (s == null) {
            return null;
        }
        // 数据库字段 2000，留一点余量
        return s.length() <= 1900 ? s : s.substring(0, 1900) + "...(已截断)";
    }
}
