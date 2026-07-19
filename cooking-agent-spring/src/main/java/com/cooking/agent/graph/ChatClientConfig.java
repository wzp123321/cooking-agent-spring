package com.cooking.agent.graph;

import com.cooking.agent.llm.Prompts;
import com.cooking.agent.skill.SkillLoader;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * ChatClient 构建
 *
 * 把 ChatModel + 默认系统提示词封装成 ChatClient，
 * 供 Graph 节点使用。
 *
 * System Prompt 组成：
 *   1) Prompts.COOKING_AGENT_SYSTEM   — 厨神小助主提示词
 *   2) SkillLoader.buildSystemPromptFragment() — 来自 .md Skill 的「角色设定 + 回答格式」
 *      （启动期已加载，可热替换）
 */
@Configuration
public class ChatClientConfig {

    @Bean
    public ChatClient cookingChatClient(ChatModel chatModel, SkillLoader skillLoader) {
        String system = Prompts.COOKING_AGENT_SYSTEM + skillLoader.buildSystemPromptFragment();
        return ChatClient.builder(chatModel)
                .defaultSystem(system)
                .build();
    }
}
