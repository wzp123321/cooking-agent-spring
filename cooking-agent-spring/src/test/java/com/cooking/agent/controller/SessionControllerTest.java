package com.cooking.agent.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * SessionController E2E 联调测试
 *
 * 覆盖：
 *   GET    /api/sessions
 *   GET    /api/history/{id}
 *   DELETE /api/sessions/{id}
 *   DELETE /api/session/{id}（别名）
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SessionControllerTest {

    @Autowired private MockMvc mvc;

    @Test
    void listSessionsReturnsOk() throws Exception {
        mvc.perform(get("/api/sessions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    void historyReturnsEmptyForUnknownSession() throws Exception {
        mvc.perform(get("/api/history/unknown-session-id-xxx"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void deleteUnknownSessionReturnsCode1() throws Exception {
        mvc.perform(delete("/api/sessions/never-existed-zzz"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.session_deleted").value(false));
    }

    @Test
    void deleteSessionAliasAlsoWorks() throws Exception {
        mvc.perform(delete("/api/session/some-id"))
                .andExpect(status().isOk());
    }
}
