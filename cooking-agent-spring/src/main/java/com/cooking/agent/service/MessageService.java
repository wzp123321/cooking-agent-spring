package com.cooking.agent.service;

import com.cooking.agent.repository.MessageMapper;
import com.cooking.agent.repository.entity.Message;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 消息服务
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MessageService {

    private final MessageMapper messageMapper;

    public Message insert(String sessionId, String role, String content,
                          String toolCallId, String toolCallsJson) {
        Message m = new Message();
        m.setSessionId(sessionId);
        m.setRole(role);
        m.setContent(content);
        m.setToolCallId(toolCallId);
        m.setToolCalls(toolCallsJson);
        m.setCreatedAt(System.currentTimeMillis());
        messageMapper.insert(m);
        return m;
    }

    public List<Message> listBySession(String sessionId) {
        return messageMapper.findBySessionId(sessionId);
    }

    public int deleteBySession(String sessionId) {
        return messageMapper.deleteBySessionId(sessionId);
    }

    public int countBySession(String sessionId) {
        return messageMapper.countBySessionId(sessionId);
    }

    public int countInteractiveToolCalls(String sessionId) {
        return messageMapper.countInteractiveToolCalls(sessionId);
    }

    public boolean hasAssistantToolCall(String sessionId, String toolCallId) {
        return messageMapper.countAssistantToolCall(sessionId, toolCallId) > 0;
    }

    public int updateToolContentByCallId(String sessionId, String toolCallId, String newContent) {
        return messageMapper.updateToolContentByCallId(sessionId, toolCallId, newContent, System.currentTimeMillis());
    }

    public boolean deleteById(Integer id) {
        return messageMapper.deleteById(id) > 0;
    }
}
