package com.preflight;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * 过关 Preflight 启动类。
 */
@SpringBootApplication
@MapperScan("com.preflight.mapper")
@EnableAsync
public class PreflightApplication {

    public static void main(String[] args) {
        SpringApplication.run(PreflightApplication.class, args);
    }
}
