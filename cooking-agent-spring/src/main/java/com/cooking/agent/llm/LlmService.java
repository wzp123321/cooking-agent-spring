package com.cooking.agent.llm;

import com.cooking.agent.tools.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;

/**
 * LLM 接入服务
 *
 * 封装 Spring AI ChatModel，对外提供：
 *   - 同步调用
 *   - 流式调用（SSE 友好）
 *   - System Prompt 注入
 *   - 多轮对话上下文管理
 *
 * 暂不直接处理工具调用（Function Calling），由 P4 Graph 编排层负责。
 */
@Service
public class LlmService {

    private static final Logger log = LoggerFactory.getLogger(LlmService.class);

    private final ChatModel chatModel;

    @Autowired
    public LlmService(ChatModel chatModel) {
        this.chatModel = chatModel;
        log.info("LlmService 初始化完成 (model={})", chatModel.getDefaultOptions().getModel());
    }

    /**
     * 简单调用：单轮对话，返回 Assistant 文案
     */
    public String chat(String userMessage) {
        Prompt prompt = buildPrompt(Prompts.COOKING_AGENT_SYSTEM, List.of(new UserMessage(userMessage)));
        ChatResponse response = chatModel.call(prompt);
        return extractText(response);
    }

    /**
     * 多轮对话：传入完整消息历史
     */
    public String chat(List<Message> history) {
        Prompt prompt = buildPrompt(Prompts.COOKING_AGENT_SYSTEM, history);
        ChatResponse response = chatModel.call(prompt);
        return extractText(response);
    }

    /**
     * 带自定义 System Prompt 的多轮调用
     */
    public String chat(String systemPrompt, List<Message> history) {
        Prompt prompt = buildPrompt(systemPrompt, history);
        ChatResponse response = chatModel.call(prompt);
        return extractText(response);
    }

    /**
     * 流式调用：每次返回新增的文本片段
     */
    public Flux<String> stream(String userMessage) {
        return stream(List.of(new UserMessage(userMessage)));
    }

    public Flux<String> stream(List<Message> history) {
        return stream(Prompts.COOKING_AGENT_SYSTEM, history);
    }

    public Flux<String> stream(String systemPrompt, List<Message> history) {
        Prompt prompt = buildPrompt(systemPrompt, history);
        return chatModel.stream(prompt)
                .map(this::extractText)
                .filter(s -> s != null && !s.isEmpty());
    }

    /**
     * 流式 + 包含思考过程（用于 ReAct 调试日志）
     */
    public Flux<ChatResponse> streamRaw(List<Message> history) {
        Prompt prompt = buildPrompt(Prompts.COOKING_AGENT_SYSTEM, history);
        return chatModel.stream(prompt);
    }

    // ── Prompt 构建 ───────────────────────────────────────

    private Prompt buildPrompt(String systemPrompt, List<Message> history) {
        List<Message> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(new SystemMessage(systemPrompt));
        }
        messages.addAll(history);
        return new Prompt(messages);
    }

    private String extractText(ChatResponse response) {
        if (response == null || response.getResult() == null) return "";
        AssistantMessage msg = response.getResult().getOutput();
        return msg == null ? "" : msg.getText();
    }

    // ── 便捷工具：构造消息 ────────────────────────────────

    public static UserMessage user(String text) {
        return new UserMessage(text);
    }

    public static AssistantMessage assistant(String text) {
        return new AssistantMessage(text);
    }
}
