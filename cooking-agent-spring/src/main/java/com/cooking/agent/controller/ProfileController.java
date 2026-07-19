package com.cooking.agent.controller;

import com.cooking.agent.repository.entity.UserProfile;
import com.cooking.agent.service.ProfileService;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 用户画像
 *
 * 端点（与原项目 1:1 兼容）：
 *   GET /api/profile  - 获取当前用户画像
 *   PUT /api/profile  - 更新用户画像
 */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    public Map<String, Object> get() {
        return Map.of("code", 0, "data", toView(profileService.getOrDefault()));
    }

    @PutMapping
    public Map<String, Object> update(@RequestBody ProfileUpdateRequest req) {
        UserProfile p = profileService.update(
                req.allergies(), req.dietType(), req.skillLevel(),
                req.disliked(), req.calorieGoal());
        return Map.of("code", 0, "data", toView(p));
    }

    private static Map<String, Object> toView(UserProfile p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.getId());
        m.put("allergies", p.getAllergies());
        m.put("diet_type", p.getDietType());
        m.put("skill_level", p.getSkillLevel());
        m.put("disliked", p.getDisliked());
        m.put("calorie_goal", p.getCalorieGoal());
        m.put("updated_at", p.getUpdatedAt());
        return m;
    }

    public record ProfileUpdateRequest(
            String allergies,
            String dietType,
            String skillLevel,
            String disliked,
            Integer calorieGoal
    ) {}
}
