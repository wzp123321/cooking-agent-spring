package com.cooking.agent.repository.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 消息实体
 */
@Data
@NoArgsConstructor
@TableName("messages")
public class Message {

    @TableId(type = IdType.AUTO)
    private Integer id;

    @TableField("session_id")
    private String sessionId;

    private String role;

    private String content;

    @TableField("tool_call_id")
    private String toolCallId;

    @TableField("tool_calls")
    private String toolCalls;

    @TableField("created_at")
    private Long createdAt;
}
