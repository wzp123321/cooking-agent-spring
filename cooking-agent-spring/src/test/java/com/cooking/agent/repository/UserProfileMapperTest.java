package com.cooking.agent.repository;

import com.cooking.agent.repository.entity.UserProfile;
import com.cooking.agent.service.ProfileService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class UserProfileMapperTest {

    @Autowired private UserProfileMapper mapper;
    @Autowired private ProfileService service;

    @Test
    void getOrDefault_returnsExistingOrCreates() {
        UserProfile p = service.getOrDefault();
        assertNotNull(p);
        assertEquals(ProfileService.DEFAULT_ID, p.getId());
        assertEquals("intermediate", p.getSkillLevel());
    }

    @Test
    void updateProfile_changesFields() {
        service.update("花生, 海鲜", "生酮", "advanced", "苦瓜", 2000);
        UserProfile loaded = mapper.selectById(ProfileService.DEFAULT_ID);
        assertEquals("花生, 海鲜", loaded.getAllergies());
        assertEquals("生酮", loaded.getDietType());
        assertEquals("advanced", loaded.getSkillLevel());
        assertEquals("苦瓜", loaded.getDisliked());
        assertEquals(2000, loaded.getCalorieGoal());
    }
}
