package com.cooking.agent.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 健康检查接口 — 与原项目 1:1 兼容
 */
@RestController
public class HealthController {

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "ok");
        body.put("agent", "cooking-ai-spring");
        body.put("version", "0.1.0");
        body.put("timestamp", Instant.now().toEpochMilli());
        return body;
    }
}
