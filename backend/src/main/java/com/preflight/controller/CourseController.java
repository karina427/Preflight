package com.preflight.controller;

import com.preflight.common.PageResult;
import com.preflight.common.Result;
import com.preflight.dto.CourseReq;
import com.preflight.dto.JoinCourseReq;
import com.preflight.service.CourseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 课程接口。
 */
@RestController
@RequestMapping("/api/courses")
@RequiredArgsConstructor
public class CourseController {

    private final CourseService courseService;

    @GetMapping
    public Result<List<Map<String, Object>>> list() {
        return Result.ok(courseService.listMine());
    }

    @PostMapping
    public Result<Map<String, Object>> create(@Valid @RequestBody CourseReq req) {
        return Result.ok(courseService.create(req));
    }

    @GetMapping("/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.ok(courseService.detail(id));
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody CourseReq req) {
        courseService.update(id, req);
        return Result.ok();
    }

    @PostMapping("/join")
    public Result<Map<String, Object>> join(@Valid @RequestBody JoinCourseReq req) {
        return Result.ok(courseService.join(req.getCode()));
    }

    @GetMapping("/{id}/members")
    public Result<PageResult<Map<String, Object>>> members(@PathVariable Long id,
                                                           @RequestParam(defaultValue = "1") int page,
                                                           @RequestParam(defaultValue = "20") int size) {
        return Result.ok(courseService.members(id, page, size));
    }
}
