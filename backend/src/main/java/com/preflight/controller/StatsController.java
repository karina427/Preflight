package com.preflight.controller;

import com.preflight.checker.CheckerRunner;
import com.preflight.common.Result;
import com.preflight.config.PreflightProperties;
import com.preflight.service.StatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 教师统计 + AI 辅助 + 健康检查。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class StatsController {

    private final StatsService statsService;
    private final CheckerRunner checkerRunner;
    private final PreflightProperties props;

    /** 全班失败分布 */
    @GetMapping("/assignments/{id}/stats")
    public Result<Map<String, Object>> stats(@PathVariable Long id) {
        return Result.ok(statsService.assignmentStats(id));
    }

    /** 单条失败解释（AI 不可用时降级为规则建议） */
    @PostMapping("/check-results/{id}/explain")
    public Result<Map<String, Object>> explain(@PathVariable Long id) {
        return Result.ok(statsService.explain(id));
    }

    /** 课后复习建议 */
    @PostMapping("/assignments/{id}/report")
    public Result<Map<String, Object>> report(@PathVariable Long id) {
        return Result.ok(statsService.report(id));
    }

    /** 健康检查 */
    @GetMapping("/health")
    public Result<Map<String, Object>> health() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "UP");
        m.put("queueSize", checkerRunner.queueSize());
        m.put("activeCount", checkerRunner.activeCount());
        m.put("docker", props.getChecker().isDockerEnabled());
        m.put("ai", props.getAi().isEnabled());
        m.put("version", "1.0.0");
        return Result.ok(m);
    }
}
