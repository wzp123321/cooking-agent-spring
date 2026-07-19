package com.cooking.agent.repository;

import com.cooking.agent.repository.entity.Session;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SessionMapperTest {

    @Autowired
    private SessionMapper mapper;

    @Test
    void insertAndFindById() {
        String id = UUID.randomUUID().toString();
        long now = System.currentTimeMillis();
        Session s = new Session();
        s.setId(id);
        s.setTitle("测试会话");
        s.setCreatedAt(now);
        s.setUpdatedAt(now);
        mapper.insert(s);

        Session loaded = mapper.selectById(id);
        assertNotNull(loaded);
        assertEquals("测试会话", loaded.getTitle());
    }

    @Test
    void findAllOrdered_returnsNewestFirst() {
        long now = System.currentTimeMillis();
        Session a = newSession("a", now);
        Session b = newSession("b", now + 1);
        mapper.insert(a);
        mapper.insert(b);

        List<Session> all = mapper.findAllOrdered();
        assertFalse(all.isEmpty());
        // b 后建，updated_at 更大，应该排第一
        assertEquals("b", all.get(0).getId());
    }

    @Test
    void updateTitle_changesTitle() {
        String id = UUID.randomUUID().toString();
        mapper.insert(newSession(id, System.currentTimeMillis()));
        int n = mapper.updateTitle(id, "新标题", System.currentTimeMillis() + 1);
        assertEquals(1, n);
        assertEquals("新标题", mapper.selectById(id).getTitle());
    }

    @Test
    void pendingInteractive_lifecycle() {
        String id = UUID.randomUUID().toString();
        mapper.insert(newSession(id, System.currentTimeMillis()));

        int set = mapper.setPendingInteractive(id, "[{\"id\":\"ask_1\"}]", System.currentTimeMillis());
        assertEquals(1, set);
        assertNotNull(mapper.selectById(id).getPendingInteractive());

        int clr = mapper.clearPendingInteractive(id, System.currentTimeMillis() + 1);
        assertEquals(1, clr);
        assertNull(mapper.selectById(id).getPendingInteractive());
    }

    private Session newSession(String id, long now) {
        Session s = new Session();
        s.setId(id);
        s.setTitle("新对话");
        s.setCreatedAt(now);
        s.setUpdatedAt(now);
        return s;
    }
}
