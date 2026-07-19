package com.cooking.agent;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.DefaultChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

import java.util.Collections;

/**
 * 测试环境 ChatModel Mock
 *
 * 测试时排除 OpenAI 自动配置，没有真实的 ChatModel bean，
 * 这里提供一个 @Primary 替代品，仅用于让 Spring 上下文能够启动。
 */
@TestConfiguration
@Profile("test")
public class TestChatModelConfig {

    @Bean
    @Primary
    public ChatModel testChatModel() {
        return new TestChatModel();
    }

    /** 最简 ChatModel 实现，返回固定文本 */
    public static class TestChatModel implements ChatModel {

        @Override
        public ChatResponse call(Prompt prompt) {
            return new ChatResponse(Collections.singletonList(
                    new Generation(new AssistantMessage("[test-mock] 收到 " +
                            prompt.getInstructions().size() + " 条消息"))));
        }

        @Override
        public reactor.core.publisher.Flux<ChatResponse> stream(Prompt prompt) {
            return reactor.core.publisher.Flux.just(call(prompt));
        }

        @Override
        public ChatOptions getDefaultOptions() {
            DefaultChatOptions opts = new DefaultChatOptions();
            opts.setModel("test-mock");
            opts.setMaxTokens(100);
            opts.setTemperature(0.0);
            return opts;
        }
    }
}
