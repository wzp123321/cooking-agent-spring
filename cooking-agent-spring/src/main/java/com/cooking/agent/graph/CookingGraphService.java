package com.cooking.agent.graph;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.agent.ReactAgentWithHuman;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.cooking.agent.llm.Prompts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * Spring AI Alibaba Graph 编排
 *
 * 封装 ReactAgentWithHuman：
 *   - LLM 节点（DeepSeek via OpenAI 协议）
 *   - 工具节点（8 个 @Tool）
 *   - Human 节点（中断/续点）
 *
 * 状态字段约定：
 *   - messages    : 完整对话历史（List<Message>）
 *   - user_input  : 用户最新输入
 *   - agent_output: 最终回答
 *   - react_steps : ReAct 推理步骤日志
 *   - interrupted : 是否处于 HITL 中断状态
 *   - thread_id   : 会话/线程 ID
 */
@Service
public class CookingGraphService {

    private static final Logger log = LoggerFactory.getLogger(CookingGraphService.class);

    private final ReactAgentWithHuman agent;
    private final CompiledGraph compiledGraph;
    private final int maxSteps;

    public CookingGraphService(ChatClient cookingChatClient,
                               List<ToolCallback> cookingToolCallbacks,
                               @Value("${cooking.agent.max-react-steps:5}") int maxSteps) throws GraphStateException {
        this.maxSteps = maxSteps;
        log.info("构建 CookingAgent: maxSteps={}, tools={}", maxSteps, cookingToolCallbacks.size());

        this.agent = new ReactAgentWithHuman(
                "cooking-agent",
                Prompts.COOKING_AGENT_SYSTEM,
                cookingChatClient,
                cookingToolCallbacks,
                maxSteps
        );
        this.compiledGraph = agent.getAndCompileGraph();
        log.info("CookingAgent Graph 编译完成");
    }

    /**
     * 同步调用：单次完整推理
     */
    public CookingAgentResult invoke(String userMessage) throws GraphRunnerException {
        OverAllState state = compiledGraph.invoke(Map.of(
                "user_input", userMessage,
                "messages", List.of()
        )).orElseThrow(() -> new IllegalStateException("Graph invoke 返回空"));

        return extractResult(state, null);
    }

    /**
     * 带上下文的调用（多轮对话）
     */
    public CookingAgentResult invoke(String userMessage, List<?> history, String threadId) throws GraphRunnerException {
        OverAllState state = compiledGraph.invoke(Map.of(
                "user_input", userMessage,
                "messages", history,
                "thread_id", threadId == null ? "" : threadId
        )).orElseThrow(() -> new IllegalStateException("Graph invoke 返回空"));

        return extractResult(state, threadId);
    }

    /**
     * 从中断状态恢复（用于 HITL 续点）
     */
    public CookingAgentResult resume(String threadId, Map<String, Object> resumeData) throws GraphRunnerException {
        log.info("从中断恢复: threadId={}, data={}", threadId, resumeData.keySet());
        OverAllState state = compiledGraph.invoke(resumeData).orElseThrow();
        return extractResult(state, threadId);
    }

    private CookingAgentResult extractResult(OverAllState state, String threadId) {
        Object output = state.value("agent_output").orElse(null);
        Object interrupted = state.value("interrupted").orElse(false);
        Object steps = state.value("react_steps").orElse(List.of());
        String tId = threadId != null ? threadId
                : state.value("thread_id").map(Object::toString).orElse("");

        return new CookingAgentResult(
                output == null ? "" : output.toString(),
                Boolean.TRUE.equals(interrupted),
                steps.toString(),
                tId,
                null
        );
    }

    public CompiledGraph getCompiledGraph() {
        return compiledGraph;
    }

    public ReactAgentWithHuman getAgent() {
        return agent;
    }

    /** Agent 执行结果 */
    public record CookingAgentResult(
            String answer,
            boolean interrupted,
            String reactSteps,
            String threadId,
            com.cooking.agent.tools.HitlContext.PendingAsk pendingAsk
    ) {}
}
