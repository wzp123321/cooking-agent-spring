package com.cooking.agent.graph;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * ChatClient 构建
 *
 * 把 ChatModel + 默认系统提示词封装成 ChatClient，
 * 供 Graph 节点使用。
 */
@Configuration
public class ChatClientConfig {

    @Bean
    public ChatClient cookingChatClient(ChatModel chatModel) {
        return ChatClient.builder(chatModel)
                .defaultSystem("你是一个专业的烹饪助手，根据用户问题调用合适的工具获取准确信息。")
                .build();
    }
}
