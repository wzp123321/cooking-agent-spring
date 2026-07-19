package com.cooking.agent.ratelimit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * RateLimitInterceptor 联调测试
 *
 * 启用严格限流（capacity=2）后，连续请求第 3 次应返回 429。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "cooking.rate-limit.enabled=true",
        "cooking.rate-limit.requests-per-second=1",
        "cooking.rate-limit.capacity=2"
})
class RateLimitInterceptorTest {

    @Autowired private MockMvc mvc;

    @Test
    void firstTwoRequestsPassThirdGetsRateLimited() throws Exception {
        // 前 2 个应通过
        mvc.perform(get("/api/sessions"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/sessions"))
                .andExpect(status().isOk());
        // 第 3 个应被限流
        mvc.perform(get("/api/sessions"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(429))
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void healthEndpointIsNotRateLimited() throws Exception {
        // /actuator/health 和 /health 都不在拦截范围内
        for (int i = 0; i < 5; i++) {
            mvc.perform(get("/health"))
                    .andExpect(status().isOk());
        }
    }
}
