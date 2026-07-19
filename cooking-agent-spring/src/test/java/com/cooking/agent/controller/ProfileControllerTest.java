package com.cooking.agent.controller;

import com.cooking.agent.service.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * ProfileController E2E 联调测试
 *
 * 注意：与其他 Profile 相关测试共享 H2 内存库，
 *      @BeforeEach 中重置 profile 为 default，避免相互污染。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProfileControllerTest {

    @Autowired private MockMvc mvc;
    @Autowired private ProfileService profileService;

    @BeforeEach
    void resetProfile() {
        // 重置为 default 状态，避免与其他测试用例相互污染
        profileService.update("", "", "intermediate", "", 0);
    }

    @Test
    void getProfileReturnsDefault() throws Exception {
        mvc.perform(get("/api/profile"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value("default"))
                .andExpect(jsonPath("$.data.skill_level").value("intermediate"));
    }

    @Test
    void updateProfileReturnsUpdated() throws Exception {
        String body = """
                {
                  "allergies": "花生, 海鲜",
                  "dietType": "素食",
                  "skillLevel": "beginner",
                  "disliked": "香菜",
                  "calorieGoal": 1800
                }
                """;
        mvc.perform(put("/api/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.diet_type").value("素食"))
                .andExpect(jsonPath("$.data.calorie_goal").value(1800));
    }
}
