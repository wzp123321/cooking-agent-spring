package com.cooking.agent.service;

import com.cooking.agent.repository.ChoiceHistoryMapper;
import com.cooking.agent.repository.entity.ChoiceHistory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 用户选择历史服务（驱动个性化推荐）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChoiceHistoryService {

    private final ChoiceHistoryMapper mapper;

    public void record(String sessionId, String question, String category, String option) {
        ChoiceHistory c = new ChoiceHistory();
        c.setSessionId(sessionId);
        c.setQuestion(question);
        c.setCategory(category == null ? "" : category);
        c.setOption(option);
        c.setChosenAt(System.currentTimeMillis());
        mapper.insert(c);
    }

    public long countByCategoryAndOption(String category, String option) {
        return mapper.countByCategoryAndOption(category, option);
    }

    public List<Map<String, Object>> topOptionsByCategory(String category, long since, int limit) {
        return mapper.topOptionsByCategory(category, since, limit);
    }
}
