package com.cooking.agent.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * IpRateLimiter 单元测试
 */
class IpRateLimiterTest {

    @Test
    void disabledLimiterAlwaysPasses() {
        IpRateLimiter limiter = new IpRateLimiter(false, 10, 20);
        HttpServletRequest req = mock(HttpServletRequest.class);
        for (int i = 0; i < 100; i++) {
            assertTrue(limiter.tryAcquire(req));
        }
    }

    @Test
    void burstWithinCapacityIsAllowed() {
        IpRateLimiter limiter = new IpRateLimiter(true, 1, 5);
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getRemoteAddr()).thenReturn("127.0.0.1");
        // 5 个瞬时请求应全通过
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.tryAcquire(req), "burst " + i);
        }
        // 第 6 个应被限流
        assertFalse(limiter.tryAcquire(req), "第 6 个应被限流");
    }

    @Test
    void differentIpsHaveSeparateBuckets() {
        IpRateLimiter limiter = new IpRateLimiter(true, 1, 3);
        HttpServletRequest r1 = mock(HttpServletRequest.class);
        HttpServletRequest r2 = mock(HttpServletRequest.class);
        when(r1.getRemoteAddr()).thenReturn("1.1.1.1");
        when(r2.getRemoteAddr()).thenReturn("2.2.2.2");
        // 每个 IP 各自能放 3 个
        for (int i = 0; i < 3; i++) {
            assertTrue(limiter.tryAcquire(r1));
            assertTrue(limiter.tryAcquire(r2));
        }
    }

    @Test
    void xForwardedForIsRespected() {
        IpRateLimiter limiter = new IpRateLimiter(true, 1, 2);
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getHeader("X-Forwarded-For")).thenReturn("9.9.9.9, 10.0.0.1");
        when(req.getRemoteAddr()).thenReturn("127.0.0.1");
        for (int i = 0; i < 2; i++) {
            assertTrue(limiter.tryAcquire(req), "burst " + i);
        }
        assertFalse(limiter.tryAcquire(req));
    }

    @Test
    void activeBucketsReflectsUniqueIps() {
        IpRateLimiter limiter = new IpRateLimiter(true, 1, 10);
        HttpServletRequest r1 = mock(HttpServletRequest.class);
        HttpServletRequest r2 = mock(HttpServletRequest.class);
        HttpServletRequest r3 = mock(HttpServletRequest.class);
        when(r1.getRemoteAddr()).thenReturn("1.1.1.1");
        when(r2.getRemoteAddr()).thenReturn("2.2.2.2");
        when(r3.getRemoteAddr()).thenReturn("1.1.1.1");
        limiter.tryAcquire(r1);
        limiter.tryAcquire(r2);
        limiter.tryAcquire(r3);
        assertEquals(2, limiter.activeBuckets());
    }
}
