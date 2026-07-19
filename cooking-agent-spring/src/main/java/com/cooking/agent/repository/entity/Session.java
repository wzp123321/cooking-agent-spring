package com.cooking.agent.repository.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 会话实体
 */
@Data
@NoArgsConstructor
@TableName("sessions")
public class Session {

    @TableId(type = IdType.ASSIGN_ID)
    private String id;

    private String title;

    @TableField("created_at")
    private Long createdAt;

    @TableField("updated_at")
    private Long updatedAt;

    @TableField("pending_interactive")
    private String pendingInteractive;
}
