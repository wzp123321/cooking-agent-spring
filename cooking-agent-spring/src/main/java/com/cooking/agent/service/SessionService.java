package com.cooking.agent.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cooking.agent.repository.SessionMapper;
import com.cooking.agent.repository.entity.Session;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 会话服务
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionService {

    private final SessionMapper sessionMapper;

    public Session createOrTouch(String sessionId, String defaultTitle) {
        long now = System.currentTimeMillis();
        if (sessionId == null || sessionId.isBlank()) {
            sessionId = UUID.randomUUID().toString();
        }
        Session exist = sessionMapper.selectById(sessionId);
        if (exist == null) {
            Session s = new Session();
            s.setId(sessionId);
            s.setTitle(defaultTitle != null ? defaultTitle : "新对话");
            s.setCreatedAt(now);
            s.setUpdatedAt(now);
            s.setPendingInteractive(null);
            sessionMapper.insert(s);
            log.info("[Session] 创建会话 id={}", sessionId);
            return s;
        }
        sessionMapper.touch(sessionId, now);
        return exist;
    }

    public Optional<Session> findById(String id) {
        return Optional.ofNullable(sessionMapper.selectById(id));
    }

    public List<Session> listAll() {
        return sessionMapper.findAllOrdered();
    }

    public void updateTitle(String id, String title) {
        sessionMapper.updateTitle(id, title, System.currentTimeMillis());
    }

    public void touch(String id) {
        sessionMapper.touch(id, System.currentTimeMillis());
    }

    public boolean deleteById(String id) {
        return sessionMapper.deleteById(id) > 0;
    }

    public void setPendingInteractive(String id, String pendingJson) {
        sessionMapper.setPendingInteractive(id, pendingJson, System.currentTimeMillis());
    }

    public void clearPendingInteractive(String id) {
        sessionMapper.clearPendingInteractive(id, System.currentTimeMillis());
    }
}
