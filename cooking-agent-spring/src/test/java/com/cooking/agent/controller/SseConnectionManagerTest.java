package com.cooking.agent.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SseConnectionManager 单元测试（不依赖 Spring 上下文）。
 *
 * 注：SseEmitter.onCompletion/onError 回调的触发依赖 Spring MVC 写入响应流。
 * 在没有 MVC 容器的情况下，回调不会执行，因此我们只验证：
 *   1. createEmitter 返回非 null 且带超时
 *   2. send 不抛异常
 *   3. complete / completeWithError 不抛异常
 *   4. 心跳 / 超时常量正确
 *
 * 端到端的"回调触发"由 ChatControllerSseTest 覆盖。
 */
class SseConnectionManagerTest {

    private final SseConnectionManager manager = new SseConnectionManager(new ObjectMapper());

    @Test
    void createEmitterReturnsNonNullWithTimeout() {
        SseEmitter emitter = manager.createEmitter();
        assertNotNull(emitter);
        assertTrue(manager.DEFAULT_TIMEOUT_MS > 60_000L,
                "默认超时应大于 60s（覆盖 Spring 默认 60s）");
    }

    @Test
    void createEmitterWithCustomTimeout() {
        SseEmitter emitter = manager.createEmitter(2000L);
        assertNotNull(emitter);
    }

    @Test
    void sendDoesNotThrowOnOpenEmitter() {
        SseEmitter emitter = manager.createEmitter();
        // send 时还没有 Handler，应被内部吞掉 IllegalStateException
        assertDoesNotThrow(() -> manager.send(emitter, "answer", "hello", Map.of("phase", "test")));
        assertDoesNotThrow(() -> manager.send(emitter, "answer", "world", null));
    }

    @Test
    void completeDoesNotThrow() {
        SseEmitter emitter = manager.createEmitter();
        assertDoesNotThrow(() -> manager.complete(emitter));
    }

    @Test
    void completeWithErrorDoesNotThrow() {
        SseEmitter emitter = manager.createEmitter();
        assertDoesNotThrow(() -> manager.completeWithError(emitter,
                new java.io.IOException("test")));
    }

    @Test
    void sendAfterCompleteDoesNotThrow() {
        SseEmitter emitter = manager.createEmitter();
        manager.complete(emitter);
        // 已关闭后再次 send 不应抛异常
        assertDoesNotThrow(() -> manager.send(emitter, "answer", "x", null));
    }

    @Test
    void heartbeatConstants() {
        assertEquals(15L, SseConnectionManager.HEARTBEAT_INTERVAL_SEC, "心跳间隔 15s");
        assertEquals(5L * 60 * 1000, SseConnectionManager.DEFAULT_TIMEOUT_MS, "默认超时 5min");
    }

    @Test
    void multipleEmittersAreIndependent() {
        SseEmitter a = manager.createEmitter();
        SseEmitter b = manager.createEmitter(1000L);
        assertNotNull(a);
        assertNotNull(b);
        // 关闭一个不影响另一个
        manager.complete(a);
        assertDoesNotThrow(() -> manager.send(b, "answer", "y", null));
    }

    @Test
    void cancelHeartbeatIsIdempotent() {
        // 不会抛异常
        manager.cancelHeartbeat("nonexistent-id");
        assertDoesNotThrow(() -> manager.cancelHeartbeat("nonexistent-id"));
    }
}
