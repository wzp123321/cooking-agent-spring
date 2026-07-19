package com.cooking.agent.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 简易 IP 限流器
 *
 * 基于 Bucket4j 8.x 的令牌桶算法：
 *   - 容量 = capacity（瞬时可放行请求数）
 *   - 补充速率 = requestsPerSecond（每秒补 N 个 token）
 *   - 按客户端 IP 维度分桶
 *
 * 配置项（application.yml）：
 *   cooking.rate-limit.enabled=true
 *   cooking.rate-limit.requests-per-second=10
 *
 * 用途：
 *   - 防止单 IP 暴力调用 LLM 工具
 *   - 保护 DeepSeek API 配额
 *
 * 限流粒度：每 IP 一个独立 bucket，1 秒 10 个 token（默认）。
 * 内存开销：每个活跃 IP 一个 Bucket 对象（约 200B），百万级 IP ≈ 200MB，可控。
 *
 * 注：当前是单实例内存版。多实例部署需改为 Redis 集中式桶（bucket4j-redis）。
 */
@Component
public class IpRateLimiter {

    private final boolean enabled;
    private final int requestsPerSecond;
    private final int capacity;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public IpRateLimiter(
            @Value("${cooking.rate-limit.enabled:true}") boolean enabled,
            @Value("${cooking.rate-limit.requests-per-second:10}") int requestsPerSecond,
            @Value("${cooking.rate-limit.capacity:20}") int capacity) {
        this.enabled = enabled;
        this.requestsPerSecond = Math.max(1, requestsPerSecond);
        this.capacity = Math.max(requestsPerSecond, capacity);
    }

    /**
     * 尝试从指定 IP 的桶中取 1 个 token
     * @return true=放行；false=被限流
     */
    public boolean tryAcquire(HttpServletRequest request) {
        if (!enabled) return true;
        String ip = resolveClientIp(request);
        Bucket bucket = buckets.computeIfAbsent(ip, k -> newBucket());
        return bucket.tryConsume(1);
    }

    public boolean isEnabled() { return enabled; }

    public int getRequestsPerSecond() { return requestsPerSecond; }

    /** 当前活跃 IP 桶数（用于监控） */
    public int activeBuckets() { return buckets.size(); }

    // ── 内部 ───────────────────────────────────────────────

    private Bucket newBucket() {
        Bandwidth limit = Bandwidth.builder()
                .capacity(capacity)
                .refillIntervally(requestsPerSecond, java.time.Duration.ofSeconds(1))
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    private String resolveClientIp(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            // 取第一个 IP
            int comma = xff.indexOf(',');
            return (comma > 0 ? xff.substring(0, comma) : xff).trim();
        }
        return req.getRemoteAddr() == null ? "unknown" : req.getRemoteAddr();
    }
}
