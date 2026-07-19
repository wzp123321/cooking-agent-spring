package com.cooking.agent.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cooking.agent.repository.entity.UserProfile;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface UserProfileMapper extends BaseMapper<UserProfile> {

    /** 全量更新画像字段 */
    @Update("UPDATE user_profiles SET " +
            "  allergies    = #{allergies}, " +
            "  diet_type    = #{dietType}, " +
            "  skill_level  = #{skillLevel}, " +
            "  disliked     = #{disliked}, " +
            "  calorie_goal = #{calorieGoal}, " +
            "  updated_at   = #{now} " +
            "WHERE id = #{id}")
    int updateProfile(@Param("id") String id,
                      @Param("allergies") String allergies,
                      @Param("dietType") String dietType,
                      @Param("skillLevel") String skillLevel,
                      @Param("disliked") String disliked,
                      @Param("calorieGoal") Integer calorieGoal,
                      @Param("now") Long now);
}
