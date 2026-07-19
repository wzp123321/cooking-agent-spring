package com.cooking.agent.tools.dto;

import java.util.List;
import java.util.Map;

/**
 * filter_by_diet 工具返回结果
 */
public record DietFilterResult(
        String dietType,
        String label,
        String description,
        List<String> forbidden,
        Map<String, String> substituteMap,
        List<String> tips,
        String dishName,
        String adaptationGuide
) {}
