package com.preflight.controller;

import com.preflight.common.Result;
import com.preflight.common.UserContext;
import com.preflight.dto.LoginReq;
import com.preflight.dto.RegisterReq;
import com.preflight.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 账号与鉴权接口。
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    public Result<Map<String, Object>> register(@Valid @RequestBody RegisterReq req) {
        return Result.ok(authService.register(req));
    }

    @PostMapping("/login")
    public Result<Map<String, Object>> login(@Valid @RequestBody LoginReq req) {
        return Result.ok(authService.login(req));
    }

    @GetMapping("/me")
    public Result<Map<String, Object>> me() {
        return Result.ok(authService.me(UserContext.id()));
    }

    @PostMapping("/logout")
    public Result<Void> logout() {
        // 无状态 JWT：前端清 token 即可。服务端黑名单在 MVP 阶段不做（见 SRS 4.1 取舍说明）
        return Result.ok();
    }
}
