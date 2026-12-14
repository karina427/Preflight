package com.preflight.controller;

import com.preflight.checker.SpecParser;
import com.preflight.common.Result;
import com.preflight.common.UserContext;
import com.preflight.dto.AssignmentReq;
import com.preflight.dto.SpecReq;
import com.preflight.service.AssignmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 作业接口。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AssignmentController {

    private final AssignmentService assignmentService;
    private final SpecParser specParser;

    @GetMapping("/courses/{courseId}/assignments")
    public Result<List<Map<String, Object>>> listByCourse(@PathVariable Long courseId) {
        return Result.ok(assignmentService.listByCourse(courseId));
    }

    @PostMapping("/courses/{courseId}/assignments")
    public Result<Map<String, Object>> create(@PathVariable Long courseId,
                                              @Valid @RequestBody AssignmentReq req) {
        return Result.ok(assignmentService.create(courseId, req));
    }

    @GetMapping("/assignments/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.ok(assignmentService.detail(id));
    }

    @PutMapping("/assignments/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody AssignmentReq req) {
        assignmentService.update(id, req);
        return Result.ok();
    }
}
