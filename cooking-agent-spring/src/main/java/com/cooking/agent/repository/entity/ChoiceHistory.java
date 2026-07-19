package com.cooking.agent.repository.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户选择历史（驱动个性化推荐）
 */
@Data
@NoArgsConstructor
@TableName("user_choice_history")
public class ChoiceHistory {

    @TableId(type = IdType.AUTO)
    private Integer id;

    @TableField("session_id")
    private String sessionId;

    private String question;

    private String category;

    /** 对应列名 option（SQL 关键字，需要反引号） */
    @TableField("`option`")
    private String option;

    @TableField("chosen_at")
    private Long chosenAt;
}
