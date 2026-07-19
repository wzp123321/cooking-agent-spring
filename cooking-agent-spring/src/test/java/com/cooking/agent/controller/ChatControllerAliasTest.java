package com.cooking.agent.controller;

import com.cooking.agent.TestChatModelConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * ChatController 别名路由 + 端点 1:1 验证
 *
 * 验证 P8 阶段新增的别名路由也工作正常：
 *   POST /api/chat             -> 同步
 *   POST /api/chat/continue    -> 续点
 *   GET  /api/chat/health      -> 健康检查
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestChatModelConfig.class)
class ChatControllerAliasTest {

    @Autowired private MockMvc mvc;

    @Test
    void healthReturnsOk() throws Exception {
        mvc.perform(get("/api/chat/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"));
    }

    @Test
    void chatAliasReturnsOk() throws Exception {
        String body = """
                { "sessionId": "alias-test-1", "message": "hi" }
                """;
        mvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void continueAliasWithoutPendingReturns400() throws Exception {
        String body = """
                { "sessionId": "never-pending-session", "choice": "x" }
                """;
        // 没有 pending 的会话 resume 应返回 400
        mvc.perform(post("/api/chat/continue")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is4xxClientError());
    }
}
