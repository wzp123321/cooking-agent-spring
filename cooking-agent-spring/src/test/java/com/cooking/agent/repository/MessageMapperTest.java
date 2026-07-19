package com.cooking.agent.repository;

import com.cooking.agent.repository.entity.Message;
import com.cooking.agent.repository.entity.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class MessageMapperTest {

    @Autowired private MessageMapper messageMapper;
    @Autowired private SessionMapper sessionMapper;

    private String sessionId;

    @BeforeEach
    void setUp() {
        sessionId = UUID.randomUUID().toString();
        Session s = new Session();
        s.setId(sessionId);
        s.setTitle("测试");
        s.setCreatedAt(System.currentTimeMillis());
        s.setUpdatedAt(System.currentTimeMillis());
        sessionMapper.insert(s);
    }

    @Test
    void insertAndListBySession() {
        long now = System.currentTimeMillis();
        messageMapper.insert(newMsg("user", "你好"));
        messageMapper.insert(newMsg("assistant", "你好!"));
        messageMapper.insert(newMsg("user", "推荐个菜"));

        List<Message> list = messageMapper.findBySessionId(sessionId);
        assertEquals(3, list.size());
        assertEquals("user", list.get(0).getRole());
    }

    @Test
    void countBySession_excludesSystem() {
        messageMapper.insert(newMsg("system", "你是一个助手"));
        messageMapper.insert(newMsg("user", "hi"));
        messageMapper.insert(newMsg("assistant", "hi"));

        int cnt = messageMapper.countBySessionId(sessionId);
        assertEquals(2, cnt);
    }

    @Test
    void deleteBySession() {
        messageMapper.insert(newMsg("user", "a"));
        messageMapper.insert(newMsg("user", "b"));
        int n = messageMapper.deleteBySessionId(sessionId);
        assertEquals(2, n);
        assertEquals(0, messageMapper.findBySessionId(sessionId).size());
    }

    @Test
    void updateToolContentByCallId() {
        Message m = newMsg("tool", "占位", "call_1", null);
        messageMapper.insert(m);

        int n = messageMapper.updateToolContentByCallId(
                sessionId, "call_1", "用户选择: 川菜", System.currentTimeMillis());
        assertEquals(1, n);
        Message updated = messageMapper.findBySessionId(sessionId).get(0);
        assertEquals("用户选择: 川菜", updated.getContent());
    }

    /**
     * 依赖 MySQL 的 JSON_SEARCH() 函数。
     * H2 测试环境无此函数 → 跳过；MySQL 生产环境正常运行。
     */
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "DB_VENDOR", matches = "mysql")
    @Test
    void hasAssistantToolCall() {
        String tcs = "[{\"id\":\"call_x\",\"function\":{\"name\":\"search_recipe\"}}]";
        Message m = new Message();
        m.setSessionId(sessionId);
        m.setRole("assistant");
        m.setContent("");
        m.setToolCalls(tcs);
        m.setCreatedAt(System.currentTimeMillis());
        messageMapper.insert(m);

        assertTrue(messageMapper.countAssistantToolCall(sessionId, "call_x") > 0);
        assertEquals(0, messageMapper.countAssistantToolCall(sessionId, "no_such"));
    }

    private Message newMsg(String role, String content) {
        return newMsg(role, content, null, null);
    }

    private Message newMsg(String role, String content, String toolCallId, String toolCalls) {
        Message m = new Message();
        m.setSessionId(sessionId);
        m.setRole(role);
        m.setContent(content);
        m.setToolCallId(toolCallId);
        m.setToolCalls(toolCalls);
        m.setCreatedAt(System.currentTimeMillis());
        return m;
    }
}
