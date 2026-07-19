package com.cooking.agent.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * SSE 连接管理器（集中管理 SseEmitter 的心跳、超时、清理）
 *
 * 解决的问题：
 *   1. SseEmitter 没有内置心跳，长时间无输出时会被代理/nginx 切断。
 *   2. 60s 默认超时太短，复杂推理（ReAct 多步）可能跑几分钟。
 *   3. 多个 SseEmitter 的 ScheduledFuture 散落各处，资源回收困难。
 *
 * 行为：
 *   - createEmitter(): 创建带心跳的 SseEmitter
 *       · 默认 5min 超时（覆盖 Spring 默认 60s）
 *       · 每 15s 发送一次 ping 事件（Comment 形式，浏览器 EventSource 不会触发 onmessage）
 *       · 注册 onCompletion / onTimeout / onError 自动取消心跳任务
 *   - send(): 推送一个 AgentEvent，失败时自动 completeWithError
 *   - sendComment(): 推送 SSE 注释（用于心跳）
 *
 * 线程模型：
 *   - 心跳调度用独立 ScheduledExecutorService，2 个核心线程
 *   - 在 @PreDestroy 里优雅关闭
 */
@Component
public class SseConnectionManager {

    private static final Logger log = LoggerFactory.getLogger(SseConnectionManager.class);

    /** 默认超时：5 分钟 */
    public static final long DEFAULT_TIMEOUT_MS = 5L * 60 * 1000;

    /** 心跳间隔：15 秒 */
    public static final long HEARTBEAT_INTERVAL_SEC = 15L;

    private final ObjectMapper objectMapper;
    private final ScheduledExecutorService heartbeatScheduler =
            Executors.newScheduledThreadPool(2, r -> {
                Thread t = new Thread(r, "sse-heartbeat");
                t.setDaemon(true);
                return t;
            });

    /** emitter id 自增（用于日志诊断） */
    private final AtomicLong idGen = new AtomicLong(0);

    /** 活跃连接表：emitterId → 心跳 future，用于清理 */
    private final Map<String, ScheduledFuture<?>> heartbeats = new ConcurrentHashMap<>();

    public SseConnectionManager(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 创建一个带心跳的 SseEmitter
     */
    public SseEmitter createEmitter() {
        return createEmitter(DEFAULT_TIMEOUT_MS);
    }

    public SseEmitter createEmitter(long timeoutMs) {
        SseEmitter emitter = new SseEmitter(timeoutMs);
        String id = "sse-" + idGen.incrementAndGet();
        emitter.onTimeout(() -> handleLifecycleEvent(id, emitter, "timeout", null));
        emitter.onCompletion(() -> handleLifecycleEvent(id, emitter, "completion", null));
        emitter.onError(t -> handleLifecycleEvent(id, emitter, "error", t));

        // 启动心跳
        ScheduledFuture<?> hb = heartbeatScheduler.scheduleAtFixedRate(
                () -> sendHeartbeat(emitter, id),
                HEARTBEAT_INTERVAL_SEC,
                HEARTBEAT_INTERVAL_SEC,
                TimeUnit.SECONDS);
        heartbeats.put(id, hb);

        log.debug("[SSE] 创建 emitter {} timeout={}ms", id, timeoutMs);
        return emitter;
    }

    /**
     * 推送一个 AgentEvent
     */
    public void send(SseEmitter emitter, String type, String content, Map<String, Object> meta) {
        try {
            String json = objectMapper.writeValueAsString(Map.of(
                    "type", type,
                    "content", content == null ? "" : content,
                    "meta", meta == null ? Map.of() : meta,
                    "ts", System.currentTimeMillis()
            ));
            emitter.send(SseEmitter.event().name(type).data(json));
        } catch (IOException | IllegalStateException e) {
            log.debug("[SSE] 推送失败 emitter 已关闭: {}", e.getMessage());
            try {
                emitter.completeWithError(e);
            } catch (Exception ignored) {}
        }
    }

    /**
     * 推送心跳（用 SSE 注释，浏览器不触发 onmessage）
     */
    public void sendHeartbeat(SseEmitter emitter, String id) {
        try {
            emitter.send(SseEmitter.event()
                    .name("ping")
                    .data(Map.of("ts", System.currentTimeMillis(), "id", id)));
        } catch (IOException | IllegalStateException e) {
            log.debug("[SSE] 心跳失败 {}: {}", id, e.getMessage());
            cancelHeartbeat(id);
        }
    }

    /**
     * 显式结束（成功）
     */
    public void complete(SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().name("close").data("done"));
        } catch (IOException | IllegalStateException ignored) {}
        try {
            emitter.complete();
        } catch (Exception ignored) {}
    }

    /**
     * 显式结束（错误）
     */
    public void completeWithError(SseEmitter emitter, Throwable t) {
        try {
            emitter.completeWithError(t);
        } catch (Exception ignored) {}
    }

    /**
     * 取消某个 emitter 的心跳任务
     */
    public void cancelHeartbeat(String id) {
        ScheduledFuture<?> hb = heartbeats.remove(id);
        if (hb != null) hb.cancel(false);
    }

    private void handleLifecycleEvent(String id, SseEmitter emitter, String reason, Throwable t) {
        cancelHeartbeat(id);
        if ("error".equals(reason) && t != null) {
            log.debug("[SSE] emitter {} 异常: {}", id, t.getMessage());
        } else {
            log.debug("[SSE] emitter {} 生命周期: {}", id, reason);
        }
    }

    @PreDestroy
    public void shutdown() {
        log.info("[SSE] 关闭心跳调度器，活跃连接={}", heartbeats.size());
        heartbeats.values().forEach(f -> f.cancel(false));
        heartbeats.clear();
        heartbeatScheduler.shutdown();
        try {
            if (!heartbeatScheduler.awaitTermination(3, TimeUnit.SECONDS)) {
                heartbeatScheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            heartbeatScheduler.shutdownNow();
        }
    }
}
