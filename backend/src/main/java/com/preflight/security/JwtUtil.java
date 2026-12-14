package com.preflight.security;

import com.preflight.common.BizException;
import com.preflight.common.UserContext;
import com.preflight.config.PreflightProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

/**
 * JWT 签发与校验。
 */
@Component
@RequiredArgsConstructor
public class JwtUtil {

    private final PreflightProperties props;
    private SecretKey key;

    @PostConstruct
    void init() {
        String secret = props.getJwt().getSecret();
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("preflight.jwt.secret 长度至少 32 字符");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String issue(Long userId, String email, String name, String role) {
        long expireMs = props.getJwt().getExpireHours() * 3600_000L;
        Date now = new Date();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(String.valueOf(userId))
                .claim("email", email)
                .claim("name", name)
                .claim("role", role)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expireMs))
                .signWith(key)
                .compact();
    }

    public UserContext.CurrentUser parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            UserContext.CurrentUser u = new UserContext.CurrentUser();
            u.setId(Long.valueOf(claims.getSubject()));
            u.setEmail(claims.get("email", String.class));
            u.setName(claims.get("name", String.class));
            u.setRole(claims.get("role", String.class));
            return u;
        } catch (Exception e) {
            throw BizException.unauthorized("登录已失效，请重新登录");
        }
    }
}
