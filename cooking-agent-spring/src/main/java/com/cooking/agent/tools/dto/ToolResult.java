package com.cooking.agent.tools.dto;

import java.util.Map;

/**
 * 工具执行结果统一封装
 *
 * 与原 TypeScript 实现保持一致：
 *   - success: 是否成功
 *   - data:    返回给 LLM 的数据
 *   - error:   错误信息
 *   - duration: 执行耗时（毫秒）
 */
public record ToolResult(
        boolean success,
        Object data,
        String error,
        Long duration
) {
    public static ToolResult ok(Object data, long durationMs) {
        return new ToolResult(true, data, null, durationMs);
    }

    public static ToolResult fail(String error, long durationMs) {
        return new ToolResult(false, null, error, durationMs);
    }

    public static ToolResult ok(Object data) {
        return new ToolResult(true, data, null, null);
    }

    public static ToolResult fail(String error) {
        return new ToolResult(false, null, error, null);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("success", success);
        if (data != null) m.put("data", data);
        if (error != null) m.put("error", error);
        if (duration != null) m.put("duration", duration);
        return m;
    }
}
