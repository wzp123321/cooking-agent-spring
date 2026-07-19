package com.cooking.agent.repository.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户画像实体（单用户，固定 id=default）
 */
@Data
@NoArgsConstructor
@TableName("user_profiles")
public class UserProfile {

    @TableId(type = IdType.ASSIGN_ID)
    private String id;

    private String allergies;

    @TableField("diet_type")
    private String dietType;

    @TableField("skill_level")
    private String skillLevel;

    private String disliked;

    @TableField("calorie_goal")
    private Integer calorieGoal;

    @TableField("created_at")
    private Long createdAt;

    @TableField("updated_at")
    private Long updatedAt;
}
