package com.cooking.agent.tools;

import com.cooking.agent.tools.dto.AskUserChoiceResult;

import java.util.List;

/**
 * HITL（Human-in-the-Loop）上下文容器
 *
 * ask_user_choice 工具的返回值会同时被序列化到 LLM 的 tool message 里，
 * 但 Graph 框架并不会主动把这个"中断"识别成控制流信号。
 *
 * 因此我们在工具执行时把原始的 question / options / category 写到这个 ThreadLocal，
 * 上层服务在 invoke 结束后读取并：
 *   1) 写入 session.pending_interactive（让会话可以"续点"）
 *   2) 通过 SSE 发送 interrupt 事件给前端
 *   3) 清空 ThreadLocal，避免污染下一次调用
 *
 * 注意：CookingAgentService.stream() 用了虚拟线程 + 同步 graph invoke，
 * 所以 ThreadLocal 足够可靠；切到真正的流式 graph 时再考虑改用 Reactor Context。
 */
public final class HitlContext {

    public record PendingAsk(
            String question,
            List<AskUserChoiceResult.Choice> options,
            String category,
            String toolCallId
    ) {}

    private static final ThreadLocal<PendingAsk> CURRENT = new ThreadLocal<>();

    private HitlContext() {}

    public static void set(PendingAsk pending) {
        CURRENT.set(pending);
    }

    public static PendingAsk get() {
        return CURRENT.get();
    }

    public static PendingAsk getAndClear() {
        PendingAsk p = CURRENT.get();
        CURRENT.remove();
        return p;
    }

    public static void clear() {
        CURRENT.remove();
    }
}
