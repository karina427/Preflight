package com.preflight.checker;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 执行器注册表：按 type 找到对应的 CheckExecutor。
 * 依赖 Spring 注入所有 CheckExecutor 实现，新增类型自动生效。
 */
@Component
@RequiredArgsConstructor
public class CheckerRegistry {

    private final List<CheckExecutor> executors;
    private Map<String, CheckExecutor> map;

    @jakarta.annotation.PostConstruct
    void init() {
        map = new HashMap<>();
        for (CheckExecutor e : executors) {
            map.put(e.type(), e);
        }
    }

    public CheckExecutor get(String type) {
        return map.get(type);
    }

    public boolean supports(String type) {
        return map.containsKey(type);
    }
}
