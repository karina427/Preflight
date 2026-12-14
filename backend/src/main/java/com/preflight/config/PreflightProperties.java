package com.preflight.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Preflight 自定义配置项，对应 application.yml 的 preflight.*。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "preflight")
public class PreflightProperties {

    private Jwt jwt = new Jwt();
    private Workspace workspace = new Workspace();
    private Checker checker = new Checker();
    private Ai ai = new Ai();

    @Data
    public static class Jwt {
        private String secret;
        private int expireHours = 168;
    }

    @Data
    public static class Workspace {
        private String root = "./workspace";
    }

    @Data
    public static class Checker {
        private int queueCapacity = 50;
        private int threads = 2;
        private long maxExtractedBytes = 209715200L;
        private int maxEntries = 2000;
        private boolean dockerEnabled = false;
        private String dockerImage = "maven:3.9-eclipse-temurin-17";
    }

    @Data
    public static class Ai {
        private boolean enabled = false;
        private String apiUrl;
        private String apiKey;
        private int timeoutSeconds = 15;
    }
}
