package com.cooking.agent.service;

import com.cooking.agent.repository.UserProfileMapper;
import com.cooking.agent.repository.entity.UserProfile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 用户画像服务（单用户，id 固定为 'default'）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProfileService {

    public static final String DEFAULT_ID = "default";

    private final UserProfileMapper profileMapper;

    public UserProfile getOrDefault() {
        UserProfile p = profileMapper.selectById(DEFAULT_ID);
        if (p == null) {
            long now = System.currentTimeMillis();
            p = new UserProfile();
            p.setId(DEFAULT_ID);
            p.setAllergies("");
            p.setDietType("");
            p.setSkillLevel("intermediate");
            p.setDisliked("");
            p.setCalorieGoal(0);
            p.setCreatedAt(now);
            p.setUpdatedAt(now);
            profileMapper.insert(p);
        }
        return p;
    }

    public UserProfile update(String allergies, String dietType, String skillLevel,
                              String disliked, Integer calorieGoal) {
        long now = System.currentTimeMillis();
        profileMapper.updateProfile(DEFAULT_ID,
                nullToEmpty(allergies),
                nullToEmpty(dietType),
                nullToEmpty(skillLevel),
                nullToEmpty(disliked),
                calorieGoal == null ? 0 : calorieGoal,
                now);
        log.info("[Profile] 更新用户画像 dietType={}, skillLevel={}, calorie={}",
                dietType, skillLevel, calorieGoal);
        return getOrDefault();
    }

    private String nullToEmpty(String s) { return s == null ? "" : s; }
}
