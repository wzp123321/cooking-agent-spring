package com.cooking.agent.controller;

import com.cooking.agent.TestChatModelConfig;
import com.cooking.agent.repository.entity.ChoiceHistory;
import com.cooking.agent.repository.entity.Session;
import com.cooking.agent.service.ChoiceHistoryService;
import com.cooking.agent.service.SessionService;
import com.cooking.agent.tools.HitlContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 验证 ChatController 的 HITL 端点：
 *   - GET  /api/chat/pending?sessionId=xxx  返回 has_pending=true 时含 question/options
 *   - POST /api/chat/resume                 校验选项并写入 ChoiceHistory
 *   - GET  /api/chat/health                 仍然 200
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestChatModelConfig.class)
class ChatControllerHitlTest {

    @Autowired private WebApplicationContext wac;
    @Autowired private SessionService sessionService;
    @Autowired private ChoiceHistoryService choiceHistoryService;
    @Autowired private ObjectMapper objectMapper;

    private MockMvc mockMvc;

    private MockMvc mockMvc() {
        if (mockMvc == null) {
            mockMvc = MockMvcBuilders.webAppContextSetup(wac).build();
        }
        return mockMvc;
    }

    @AfterEach
    void cleanup() {
        HitlContext.clear();
    }

    @Test
    void healthEndpointWorks() throws Exception {
        mockMvc().perform(get("/api/chat/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"));
    }

    @Test
    void pendingReturnsHasPendingFalseWhenNone() throws Exception {
        String sessionId = "test-no-pending-" + System.nanoTime();
        sessionService.createOrTouch(sessionId, "test");

        mockMvc().perform(get("/api/chat/pending").param("sessionId", sessionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.has_pending").value(false));
    }

    @Test
    void pendingReturnsQuestionAndOptionsWhenSet() throws Exception {
        String sessionId = "test-with-pending-" + System.nanoTime();
        sessionService.createOrTouch(sessionId, "test");

        String json = """
                {
                  "question": "你偏好哪种口味？",
                  "options": [
                    {"value": "spicy", "label": "重辣"},
                    {"value": "mild", "label": "清淡"}
                  ],
                  "category": "taste"
                }
                """;
        sessionService.setPendingInteractive(sessionId, json);

        mockMvc().perform(get("/api/chat/pending").param("sessionId", sessionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.has_pending").value(true))
                .andExpect(jsonPath("$.question").value("你偏好哪种口味？"))
                .andExpect(jsonPath("$.options[0].value").value("spicy"))
                .andExpect(jsonPath("$.options[1].value").value("mild"))
                .andExpect(jsonPath("$.category").value("taste"));
    }

    @Test
    void resumeRejectsUnknownOption() throws Exception {
        String sessionId = "test-resume-bad-" + System.nanoTime();
        sessionService.createOrTouch(sessionId, "test");
        String json = """
                {
                  "question": "你偏好哪种口味？",
                  "options": [
                    {"value": "spicy", "label": "重辣"},
                    {"value": "mild", "label": "清淡"}
                  ],
                  "category": "taste"
                }
                """;
        sessionService.setPendingInteractive(sessionId, json);

        Map<String, String> body = Map.of(
                "sessionId", sessionId,
                "choice", "invalid_value");

        mockMvc().perform(post("/api/chat/resume")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void resumeWithoutPendingReturnsError() throws Exception {
        String sessionId = "test-resume-empty-" + System.nanoTime();
        sessionService.createOrTouch(sessionId, "test");

        Map<String, String> body = Map.of(
                "sessionId", sessionId,
                "choice", "spicy");

        // IllegalStateException → 404 NOT_FOUND（@ExceptionHandler 处理）
        mockMvc().perform(post("/api/chat/resume")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }
}
