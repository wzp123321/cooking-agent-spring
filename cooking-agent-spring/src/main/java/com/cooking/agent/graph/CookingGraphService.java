package com.cooking.agent.graph;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.cooking.agent.llm.Prompts;
import com.cooking.agent.tools.HitlContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Spring AI Alibaba Graph 编排
 *
 * 封装 {@link ReactAgent}（不带 Human 的版本）：
 *   - LLM 节点（DeepSeek via OpenAI 协议）
 *   - 工具节点（8+1 个 @Tool，含 ask_user_choice）
 *   - 完整 ReAct 循环（maxSteps 步内强制 final_answer）
 *
 * 为什么用 ReactAgent 而不是 ReactAgentWithHuman：
 *   - 1.0.0.3 版本的 ReactAgentWithHuman 在 graph 每次执行边路由时都会调用
 *     HumanNode.think()，而该方法硬依赖 OverAllState.humanFeedback() 不为 null，
 *     会触发 NullPointerException（state.humanFeedback.nextNodeId）。
 *   - 我们的 HITL（ask_user_choice）走自定义路径（工具 + HitlContext），
 *     完全不依赖 graph 原生的 human 节点，所以切到普通 ReactAgent 即可。
 *
 * 状态字段约定：
 *   - messages    : 完整对话历史
 *   - user_input  : 用户最新输入
 *   - agent_output: 最终回答
 *   - thread_id   : 会话/线程 ID
 */
@Service
public class CookingGraphService {

    private static final Logger log = LoggerFactory.getLogger(CookingGraphService.class);

    private final ReactAgent agent;
    private final CompiledGraph compiledGraph;
    @SuppressWarnings("unused")
    private final int maxSteps;

    public CookingGraphService(ChatClient cookingChatClient,
                               List<ToolCallback> cookingToolCallbacks,
                               @Value("${cooking.agent.max-react-steps:5}") int maxSteps) throws GraphStateException {
        this.maxSteps = maxSteps;
        log.info("构建 CookingAgent(ReactAgent): maxSteps={}, tools={}", maxSteps, cookingToolCallbacks.size());

        this.agent = new ReactAgent(
                "cooking-agent",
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
        String answer = extractAnswer(state);
        Object steps = state.value("react_steps").orElse(List.of());
        String tId = threadId != null ? threadId
                : state.value("thread_id").map(Object::toString).orElse("");

        if (log.isDebugEnabled()) {
            log.debug("[Graph] extractResult threadId={} answer.len={} keys={}",
                    tId, answer == null ? 0 : answer.length(), state.data().keySet());
        }

        return new CookingAgentResult(
                answer == null ? "" : answer,
                false,
                steps.toString(),
                tId,
                null
        );
    }

    /**
     * 从 State 中提取最终答案。
     *
     * Spring AI Alibaba ReactAgent 1.0.0.3 的状态键约定：
     *   - messages      : 完整对话历史（每轮追加），最后一条 assistant 消息即为答案
     *   - llm_response  : LlmNode 写入的最近一次 LLM 响应（AssistantMessage / Generation）
     *
     * 优先取 llm_response（结构化），回退到 messages 末尾的 AssistantMessage。
     */
    @SuppressWarnings("unchecked")
    private String extractAnswer(OverAllState state) {
        // 1) llm_response（LlmNode 写入的 AssistantMessage）
        Optional<Object> llmResp = state.value("llm_response");
        if (llmResp.isPresent()) {
            Object v = llmResp.get();
            if (v instanceof AssistantMessage am) {
                return am.getText();
            }
            if (v instanceof Map<?, ?> m) {
                // chatResponse / Generation 反序列化形式
                Object text = m.get("text");
                if (text == null) text = m.get("content");
                if (text == null) {
                    Object output = m.get("output");
                    if (output instanceof Map<?, ?> out) {
                        text = out.get("text");
                        if (text == null) text = out.get("content");
                    }
                }
                if (text != null) return text.toString();
            }
            if (v != null) {
                // 其他形态：toString 作为兜底
                String s = v.toString();
                // 过滤空对象
                if (s != null && !s.isEmpty() && !s.equals("null")) {
                    return s;
                }
            }
        }

        // 2) 回退到 messages 最后一条 assistant
        Optional<Object> msgsOpt = state.value("messages");
        if (msgsOpt.isPresent() && msgsOpt.get() instanceof List<?> list) {
            for (int i = list.size() - 1; i >= 0; i--) {
                Object item = list.get(i);
                if (item instanceof AssistantMessage am) {
                    return am.getText();
                }
                if (item instanceof Map<?, ?> m) {
                    Object role = m.get("role");
                    if (role != null && "assistant".equalsIgnoreCase(role.toString())) {
                        Object content = m.get("content");
                        if (content == null) content = m.get("text");
                        if (content != null) return content.toString();
                    }
                }
                if (item instanceof Message msg
                        && "assistant".equalsIgnoreCase(msg.getMessageType().getValue())) {
                    return msg.getText();
                }
            }
        }
        return "";
    }

    public CompiledGraph getCompiledGraph() {
        return compiledGraph;
    }

    public ReactAgent getAgent() {
        return agent;
    }

    /** Agent 执行结果 */
    public record CookingAgentResult(
            String answer,
            boolean interrupted,
            String reactSteps,
            String threadId,
            HitlContext.PendingAsk pendingAsk
    ) {}
}
