package com.cooking.agent.controller;

import com.cooking.agent.repository.entity.Session;
import com.cooking.agent.service.MessageService;
import com.cooking.agent.service.SessionService;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 会话管理
 *
 * 端点（与原项目 1:1 兼容）：
 *   GET    /api/sessions                 - 会话列表
 *   GET    /api/history/{id}             - 获取对话历史
 *   DELETE /api/sessions/{id}            - 清除指定会话（含消息）
 *   DELETE /api/session/{id}             - 同上（与原项目别名一致）
 */
@RestController
@RequestMapping("/api")
public class SessionController {

    private final SessionService sessionService;
    private final MessageService messageService;

    public SessionController(SessionService sessionService, MessageService messageService) {
        this.sessionService = sessionService;
        this.messageService = messageService;
    }

    /** GET /api/sessions */
    @GetMapping("/sessions")
    public Map<String, Object> listSessions() {
        List<Session> all = sessionService.listAll();
        List<Map<String, Object>> items = all.stream().map(s -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("title", s.getTitle());
            m.put("created_at", s.getCreatedAt());
            m.put("updated_at", s.getUpdatedAt());
            m.put("has_pending", s.getPendingInteractive() != null);
            return m;
        }).toList();
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("code", 0);
        resp.put("total", items.size());
        resp.put("data", items);
        return resp;
    }

    /** GET /api/history/{id} */
    @GetMapping("/history/{id}")
    public Map<String, Object> history(@PathVariable("id") String sessionId) {
        List<Map<String, Object>> messages = messageService.listBySession(sessionId).stream()
                .map(msg -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("role", msg.getRole());
                    m.put("content", msg.getContent());
                    m.put("created_at", msg.getCreatedAt());
                    if (msg.getToolCallId() != null) m.put("tool_call_id", msg.getToolCallId());
                    if (msg.getToolCalls() != null) m.put("tool_calls", msg.getToolCalls());
                    return m;
                }).toList();
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("code", 0);
        resp.put("session_id", sessionId);
        resp.put("total", messages.size());
        resp.put("data", messages);
        return resp;
    }

    /** DELETE /api/sessions/{id} */
    @DeleteMapping("/sessions/{id}")
    public Map<String, Object> deleteSession(@PathVariable("id") String sessionId) {
        // 1) 删除所有消息
        int msgDeleted = messageService.deleteBySession(sessionId);
        // 2) 删除会话本身
        boolean ok = sessionService.deleteById(sessionId);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("code", ok ? 0 : 1);
        resp.put("session_id", sessionId);
        resp.put("messages_deleted", msgDeleted);
        resp.put("session_deleted", ok);
        return resp;
    }

    /** DELETE /api/session/{id} - 别名（与原项目路径一致） */
    @DeleteMapping("/session/{id}")
    public Map<String, Object> deleteSessionAlias(@PathVariable("id") String sessionId) {
        return deleteSession(sessionId);
    }
}
