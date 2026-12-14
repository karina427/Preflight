package com.preflight.service;

import com.preflight.common.BizException;
import com.preflight.dto.LoginReq;
import com.preflight.dto.RegisterReq;
import com.preflight.entity.User;
import com.preflight.mapper.UserMapper;
import com.preflight.security.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 账号与鉴权。
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    @Transactional
    public Map<String, Object> register(RegisterReq req) {
        if (userMapper.findByEmail(req.getEmail()) != null) {
            throw BizException.of("该邮箱已注册");
        }
        if ("STUDENT".equals(req.getRole())) {
            if (req.getStudentNo() == null || req.getStudentNo().isBlank()) {
                throw BizException.of("学生注册需填写学号");
            }
        }

        User u = new User();
        u.setEmail(req.getEmail());
        u.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        u.setName(req.getName());
        u.setRole(req.getRole());
        u.setStudentNo("STUDENT".equals(req.getRole()) ? req.getStudentNo() : null);
        userMapper.insert(u);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", u.getId());
        out.put("email", u.getEmail());
        out.put("name", u.getName());
        out.put("role", u.getRole());
        return out;
    }

    public Map<String, Object> login(LoginReq req) {
        User u = userMapper.findByEmail(req.getEmail());
        if (u == null || !passwordEncoder.matches(req.getPassword(), u.getPasswordHash())) {
            throw BizException.of("邮箱或密码错误");
        }
        String token = jwtUtil.issue(u.getId(), u.getEmail(), u.getName(), u.getRole());

        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", u.getId());
        user.put("email", u.getEmail());
        user.put("name", u.getName());
        user.put("role", u.getRole());
        user.put("studentNo", u.getStudentNo());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("token", token);
        out.put("user", user);
        return out;
    }

    public Map<String, Object> me(Long userId) {
        User u = userMapper.findById(userId);
        if (u == null) {
            throw BizException.unauthorized("用户不存在");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", u.getId());
        out.put("email", u.getEmail());
        out.put("name", u.getName());
        out.put("role", u.getRole());
        out.put("studentNo", u.getStudentNo());
        return out;
    }
}
