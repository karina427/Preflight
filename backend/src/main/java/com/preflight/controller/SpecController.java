package com.preflight.controller;

import com.preflight.checker.SpecParser;
import com.preflight.common.Result;
import com.preflight.common.UserContext;
import com.preflight.dto.SpecReq;
import com.preflight.service.AssignmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 清单接口：发布、列表、详情、在线校验。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SpecController {

    private final AssignmentService assignmentService;
    private final SpecParser specParser;

    /** 发布清单（版本自增） */
    @PostMapping("/assignments/{assignmentId}/specs")
    public Result<Map<String, Object>> publish(@PathVariable Long assignmentId,
                                               @Valid @RequestBody SpecReq req) {
        return Result.ok(assignmentService.publishSpec(assignmentId, req.getYamlContent()));
    }

    /** 清单版本列表 */
    @GetMapping("/assignments/{assignmentId}/specs")
    public Result<List<Map<String, Object>>> list(@PathVariable Long assignmentId) {
        return Result.ok(assignmentService.listSpecs(assignmentId));
    }

    /** 清单详情 */
    @GetMapping("/specs/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.ok(assignmentService.specDetail(id));
    }

    /** 在线校验 YAML（不落库） */
    @PostMapping("/specs/validate")
    public Result<Map<String, Object>> validate(@Valid @RequestBody SpecReq req) {
        UserContext.requireTeacher();
        return Result.ok(specParser.validateToMap(req.getYamlContent()));
    }
}
