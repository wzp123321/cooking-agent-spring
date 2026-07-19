package com.cooking.agent.controller;

import com.cooking.agent.graph.CookingGraphService.CookingAgentResult;
import com.cooking.agent.service.CookingAgentService;
import com.cooking.agent.service.CookingAgentService.AgentEvent;
import com.cooking.agent.tools.HitlContext.PendingAsk;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 聊天 Controller
 *
 * 端点：
 *   POST /api/chat             - 同步调用，返回完整结果（interrupted=true 时含 pendingAsk）
 *   POST /api/chat/sync        - 同上的别名（便于 P8 E2E 与老客户端路径对齐）
 *   POST /api/chat/stream      - SSE 流式调用，含 progress / tool_call / tool_result /
 *                                answer / interrupt / final / end / error + 每 15s 心跳
 *   POST /api/chat/resume      - HITL 续点：用户做出选择后重新推理
 *   POST /api/chat/continue    - 同上的别名（与原 cooking-agent 路径一致）
 *   GET  /api/chat/pending     - 拉取会话当前的 pending 中断（断线重连用）
 *   GET  /api/chat/health      - 健康检查
 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final CookingAgentService agentService;
    private final SseConnectionManager sseManager;
    private final ObjectMapper objectMapper;

    @Autowired
    public ChatController(CookingAgentService agentService,
                          SseConnectionManager sseManager,
                          ObjectMapper objectMapper) {
        this.agentService = agentService;
        this.sseManager = sseManager;
        this.objectMapper = objectMapper;
    }

    /**
     * 同步调用
     */
    @PostMapping("/sync")
    public Map<String, Object> sync(@RequestBody ChatRequest req) throws Exception {
        CookingAgentResult result = agentService.chat(req.sessionId(), req.message());
        return resultAsMap(result);
    }

    /** POST /api/chat - 与原 cooking-agent 1:1 路径 */
    @PostMapping
    public Map<String, Object> chat(@RequestBody ChatRequest req) throws Exception {
        return sync(req);
    }

    /**
     * SSE 流式调用
     *
     * 心跳：每 15s 推送一次 ping 事件（由 SseConnectionManager 调度）
     * 超时：默认 5 分钟（覆盖 Spring MVC 60s 默认）
     * 完成：业务流发出 end 事件后，Controller 主动关闭 emitter
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestBody ChatRequest req) {
        SseEmitter emitter = sseManager.createEmitter();
        agentService.stream(req.sessionId(), req.message())
                .doOnNext(event -> forwardEvent(emitter, event))
                .doOnError(err -> {
                    log.error("SSE 流式错误", err);
                    sseManager.send(emitter, "error",
                            err.getMessage() == null ? "unknown" : err.getMessage(), Map.of());
                    sseManager.completeWithError(emitter, err);
                })
                .doOnComplete(() -> sseManager.complete(emitter))
                .subscribe();
        return emitter;
    }

    /**
     * HITL 续点
     */
    @PostMapping("/resume")
    public Map<String, Object> resume(@RequestBody ResumeRequest req) throws Exception {
        CookingAgentResult result = agentService.resume(req.sessionId(), req.choice());
        return resultAsMap(result);
    }

    /** POST /api/chat/continue - 与原 cooking-agent 1:1 路径 */
    @PostMapping("/continue")
    public Map<String, Object> continueChat(@RequestBody ResumeRequest req) throws Exception {
        return resume(req);
    }

    /**
     * 拉取 pending（断线重连/刷新页面用）
     */
    @GetMapping("/pending")
    public Map<String, Object> pending(@RequestParam("sessionId") String sessionId) {
        PendingAsk p = agentService.getPending(sessionId);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("session_id", sessionId);
        resp.put("has_pending", p != null);
        if (p != null) {
            resp.put("question", p.question());
            resp.put("options", p.options());
            resp.put("category", p.category());
        }
        return resp;
    }

    /**
     * 健康检查
     */
    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("status", "ok", "service", "cooking-agent");
    }

    // ── 异常映射：把 Service 层异常翻译为正确的 HTTP 状态码 ──

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequest(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("code", 400, "message", e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, Object>> handleConflict(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("code", 404, "message", e.getMessage()));
    }

    // ── 工具方法 ───────────────────────────────────────────

    private Map<String, Object> resultAsMap(CookingAgentResult result) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("answer", result.answer());
        data.put("session_id", result.threadId());
        data.put("interrupted", result.interrupted());
        if (result.pendingAsk() != null) {
            Map<String, Object> pending = new LinkedHashMap<>();
            pending.put("question", result.pendingAsk().question());
            pending.put("options", result.pendingAsk().options());
            pending.put("category", result.pendingAsk().category());
            data.put("pending_ask", pending);
        }
        return Map.of("code", 0, "data", data);
    }

    /** 把 AgentEvent 转发给 SseConnectionManager 统一推送 */
    private void forwardEvent(SseEmitter emitter, AgentEvent event) {
        // 业务 end 事件触发后，Controller 主动关闭（但心跳任务会被 onCompletion 回调清理）
        if ("end".equals(event.type())) {
            sseManager.complete(emitter);
            return;
        }
        sseManager.send(emitter, event.type(), event.content(), event.meta());
    }

    /** 同步/流式请求体 */
    public record ChatRequest(String sessionId, String message) {}

    /** 续点请求体 */
    public record ResumeRequest(String sessionId, String choice) {}
}
