package com.preflight.controller;

import com.preflight.common.PageResult;
import com.preflight.common.Result;
import com.preflight.service.SubmissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 提交与检查结果接口。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SubmissionController {

    private final SubmissionService submissionService;

    /** 上传提交（multipart，字段名 file） */
    @PostMapping("/assignments/{assignmentId}/submissions")
    public Result<Map<String, Object>> upload(@PathVariable Long assignmentId,
                                              @RequestParam("file") MultipartFile file) {
        return Result.ok(submissionService.upload(assignmentId, file));
    }

    /** 提交状态 / 进度（前端 2 秒轮询） */
    @GetMapping("/submissions/{id}")
    public Result<Map<String, Object>> status(@PathVariable Long id) {
        return Result.ok(submissionService.status(id));
    }

    /** 检查报告 */
    @GetMapping("/submissions/{id}/results")
    public Result<Map<String, Object>> results(@PathVariable Long id) {
        return Result.ok(submissionService.results(id));
    }

    /** 我的提交历史 */
    @GetMapping("/assignments/{id}/my-submissions")
    public Result<List<Map<String, Object>>> mySubmissions(@PathVariable Long id) {
        return Result.ok(submissionService.mySubmissions(id));
    }

    /** 教师端全班提交列表 */
    @GetMapping("/assignments/{id}/submissions")
    public Result<PageResult<Map<String, Object>>> listLatest(@PathVariable Long id,
                                                             @RequestParam(required = false) String status,
                                                             @RequestParam(defaultValue = "1") int page,
                                                             @RequestParam(defaultValue = "20") int size) {
        return Result.ok(submissionService.listLatest(id, status, page, size));
    }

    /** 教师重跑检查 */
    @PostMapping("/submissions/{id}/regrade")
    public Result<Map<String, Object>> regrade(@PathVariable Long id) {
        return Result.ok(submissionService.regrade(id));
    }
}
