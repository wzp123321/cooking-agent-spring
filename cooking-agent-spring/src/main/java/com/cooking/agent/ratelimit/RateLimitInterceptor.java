package com.cooking.agent.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 限流拦截器
 *
 * 挂在 /api/** 路径上（详见 WebMvcConfig 注册）。
 * 被限流时返回 HTTP 429 + JSON 错误体，便于前端识别。
 */
@Component
public class RateLimitInterceptor implements HandlerInterceptor {

    private final IpRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;

    @Autowired
    public RateLimitInterceptor(IpRateLimiter rateLimiter, ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (rateLimiter.tryAcquire(request)) {
            return true;
        }
        // 被限流
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Retry-After", "1");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", 429);
        body.put("message", "请求过于频繁，请稍后再试（限流：每秒 "
                + rateLimiter.getRequestsPerSecond() + " 次）");
        objectMapper.writeValue(response.getOutputStream(), body);
        return false;
    }
}
