package com.cooking.agent.repository;

import com.cooking.agent.repository.entity.ChoiceHistory;
import com.cooking.agent.repository.entity.Session;
import com.cooking.agent.service.ChoiceHistoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ChoiceHistoryMapperTest {

    @Autowired private ChoiceHistoryMapper mapper;
    @Autowired private ChoiceHistoryService service;
    @Autowired private SessionMapper sessionMapper;

    private String sessionId;

    @BeforeEach
    void setUp() {
        sessionId = UUID.randomUUID().toString();
        Session s = new Session();
        s.setId(sessionId);
        s.setTitle("t");
        s.setCreatedAt(System.currentTimeMillis());
        s.setUpdatedAt(System.currentTimeMillis());
        sessionMapper.insert(s);
    }

    @Test
    void recordAndCount() {
        service.record(sessionId, "想吃什么口味?", "taste", "川菜");
        service.record(sessionId, "想吃什么口味?", "taste", "川菜");
        service.record(sessionId, "想吃什么口味?", "taste", "粤菜");

        long cnt = service.countByCategoryAndOption("taste", "川菜");
        assertEquals(2, cnt);
        assertEquals(1, service.countByCategoryAndOption("taste", "粤菜"));
    }

    @Test
    void topOptionsByCategory() {
        for (int i = 0; i < 3; i++) service.record(sessionId, "q", "cuisine", "川菜");
        for (int i = 0; i < 1; i++) service.record(sessionId, "q", "cuisine", "粤菜");
        for (int i = 0; i < 2; i++) service.record(sessionId, "q", "cuisine", "鲁菜");

        List<Map<String, Object>> top = service.topOptionsByCategory("cuisine", 0L, 5);
        assertEquals(3, top.size());
        assertEquals("川菜", top.get(0).get("opt"));
    }
}
