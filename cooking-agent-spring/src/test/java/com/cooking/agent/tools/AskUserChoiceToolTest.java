package com.cooking.agent.tools;

import com.cooking.agent.TestChatModelConfig;
import com.cooking.agent.tools.HitlContext.PendingAsk;
import com.cooking.agent.tools.dto.AskUserChoiceResult;
import com.cooking.agent.tools.dto.AskUserChoiceResult.Choice;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证 ask_user_choice 工具：
 *   1) Spring Bean 注册 & @Tool 注解存在
 *   2) 工具名常量 = "ask_user_choice"
 *   3) 触发时往 HitlContext 写入 PendingAsk
 *   4) 返回 AskUserChoiceResult.interrupt=true
 *   5) 选项 < 2 / 空白值校验
 *   6) 选项 > 6 截断
 *   7) HitlContext.getAndClear 行为
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestChatModelConfig.class)
class AskUserChoiceToolTest {

    @Autowired private ApplicationContext ctx;
    @Autowired private AskUserChoiceTool askUserChoiceTool;

    @AfterEach
    void cleanup() {
        HitlContext.clear();
    }

    @Test
    void toolBeanIsRegistered() {
        assertTrue(ctx.containsBean("askUserChoiceTool"));
        assertNotNull(askUserChoiceTool);
    }

    @Test
    void toolNameMatchesContract() {
        assertEquals("ask_user_choice", AskUserChoiceTool.TOOL_NAME);
    }

    @Test
    void hasExactlyOneToolAnnotatedMethod() {
        long count = Arrays.stream(askUserChoiceTool.getClass().getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Tool.class))
                .count();
        assertEquals(1, count, "AskUserChoiceTool 应有且仅有 1 个 @Tool 方法");
    }

    @Test
    void invokeWritesHitlContextAndReturnsInterrupt() {
        HitlContext.clear();
        List<Choice> opts = List.of(
                new Choice("spicy", "重辣", "川菜风格"),
                new Choice("mild", "清淡", "粤菜风格"));

        AskUserChoiceResult r = askUserChoiceTool.askUserChoice(
                "你偏好哪种口味？", opts, "taste", null);

        assertTrue(r.interrupt(), "返回值应标记 interrupt=true");
        assertEquals("你偏好哪种口味？", r.question());
        assertEquals("taste", r.category());
        assertEquals(2, r.options().size());

        PendingAsk pending = HitlContext.get();
        assertNotNull(pending, "HitlContext 应被工具写入");
        assertEquals("你偏好哪种口味？", pending.question());
        assertEquals(2, pending.options().size());
        assertEquals("spicy", pending.options().get(0).value());
    }

    @Test
    void rejectsLessThanTwoValidOptions() {
        // 只有 1 个有效选项
        List<Choice> opts = List.of(new Choice("only", "唯一", null));
        assertThrows(IllegalArgumentException.class,
                () -> askUserChoiceTool.askUserChoice("问？", opts, "x", null));
    }

    @Test
    void rejectsAllBlankOptions() {
        List<Choice> opts = Arrays.asList(
                new Choice("", "", null),
                new Choice(null, "label", null));
        assertThrows(IllegalArgumentException.class,
                () -> askUserChoiceTool.askUserChoice("问？", opts, "x", null));
    }

    @Test
    void truncatesMoreThanSixOptions() {
        HitlContext.clear();
        List<Choice> opts = List.of(
                new Choice("a", "A", null),
                new Choice("b", "B", null),
                new Choice("c", "C", null),
                new Choice("d", "D", null),
                new Choice("e", "E", null),
                new Choice("f", "F", null),
                new Choice("g", "G", null),
                new Choice("h", "H", null));
        AskUserChoiceResult r = askUserChoiceTool.askUserChoice("问？", opts, "x", null);
        assertEquals(6, r.options().size(), "应截断到 6 个");
        assertEquals("a", r.options().get(0).value());
        assertEquals("f", r.options().get(5).value());
    }

    @Test
    void defaultCategoryIsOther() {
        HitlContext.clear();
        List<Choice> opts = List.of(
                new Choice("a", "A", null),
                new Choice("b", "B", null));
        AskUserChoiceResult r = askUserChoiceTool.askUserChoice("问？", opts, null, null);
        assertEquals("other", r.category());
    }

    @Test
    void hitlContextGetAndClearRemovesValue() throws Exception {
        HitlContext.set(new PendingAsk("q", List.of(new Choice("a", "A", null)), "x", "tid"));
        PendingAsk p = HitlContext.getAndClear();
        assertNotNull(p);
        assertEquals("q", p.question());
        assertNull(HitlContext.get(), "getAndClear 后应清空");
    }

    @Test
    void hitlContextClearDoesNotReturn() throws Exception {
        HitlContext.set(new PendingAsk("q", List.of(new Choice("a", "A", null)), "x", "tid"));
        HitlContext.clear();
        assertNull(HitlContext.get());
    }
}
