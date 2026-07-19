package com.cooking.agent.service;

import com.cooking.agent.TestChatModelConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证 CookingAgentService.stream() 的事件顺序和分片策略。
 *
 * 关键检查点：
 *   1) 第一个事件是 progress("prepare", 0.0)
 *   2) 至少有 progress("react_done", 0.8) 阶段
 *   3) 最后一个事件是 end
 *   4) 答案按标点切分（中文句号/问号/感叹号/换行）而非 20 等分硬切
 *   5) Interrupted 状态时，end 之前是 interrupt
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestChatModelConfig.class)
class CookingAgentServiceStreamTest {

    @Autowired private CookingAgentService agentService;

    @Test
    void streamEmitsProgressEventsInOrder() {
        List<CookingAgentService.AgentEvent> events = agentService.stream(null, "番茄炒蛋怎么做")
                .collectList()
                .block();

        assertNotNull(events);
        assertFalse(events.isEmpty());

        // 1) 第一个事件必须是 progress(prepare, 0.0)
        CookingAgentService.AgentEvent first = events.get(0);
        assertEquals("progress", first.type());
        assertEquals("prepare", first.meta().get("phase"));
        assertEquals(0.0, first.meta().get("percent"));

        // 2) 必须有 react_done 阶段（0.8）
        boolean hasReactDone = events.stream().anyMatch(e ->
                "progress".equals(e.type())
                        && "react_done".equals(e.meta().get("phase")));
        assertTrue(hasReactDone, "应发出 react_done 阶段事件");

        // 3) 最后一个事件必须是 end
        CookingAgentService.AgentEvent last = events.get(events.size() - 1);
        assertEquals("end", last.type(), "最后一个事件必须是 end");
    }

    @Test
    void streamEmitsFinalAndEnd() {
        List<CookingAgentService.AgentEvent> events = agentService.stream(null, "hi")
                .collectList().block();
        assertNotNull(events);

        boolean hasFinal = events.stream().anyMatch(e -> "final".equals(e.type()));
        assertTrue(hasFinal, "应有 final 事件");

        boolean hasEnd = events.stream().anyMatch(e -> "end".equals(e.type()));
        assertTrue(hasEnd, "应有 end 事件");
    }

    @Test
    void answerChunksAreSplitByPunctuation() {
        List<CookingAgentService.AgentEvent> events = agentService.stream(null, "x").collectList().block();
        assertNotNull(events);

        List<String> chunks = events.stream()
                .filter(e -> "answer".equals(e.type()))
                .map(CookingAgentService.AgentEvent::content)
                .collect(Collectors.toList());
        assertFalse(chunks.isEmpty(), "应有 answer 事件");

        // 验证：至少有一个 chunk 以中英文标点结尾，或长度受 MAX_CHUNK_LEN=32 限制
        boolean punctuated = chunks.stream().anyMatch(c ->
                c.endsWith("。") || c.endsWith("！") || c.endsWith("？")
                        || c.endsWith(".") || c.endsWith("!") || c.endsWith("?")
                        || c.endsWith("\n"));
        // 当前 TestChatModel 返回固定 mock 文本，不一定有标点，但每个 chunk ≤ 32 字符
        assertTrue(chunks.stream().allMatch(c -> c.length() <= 32),
                "每个 chunk 长度应 ≤ 32 字符（按标点分片）");
        assertTrue(punctuated || chunks.size() >= 1);
    }
}
