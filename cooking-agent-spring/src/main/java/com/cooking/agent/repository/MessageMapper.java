package com.cooking.agent.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cooking.agent.repository.entity.Message;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface MessageMapper extends BaseMapper<Message> {

    /** 列出某会话的全部消息，按时间升序 */
    @Select("SELECT * FROM messages WHERE session_id = #{sessionId} ORDER BY created_at ASC, id ASC")
    List<Message> findBySessionId(@Param("sessionId") String sessionId);

    /** 删除某会话的全部消息 */
    @Delete("DELETE FROM messages WHERE session_id = #{sessionId}")
    int deleteBySessionId(@Param("sessionId") String sessionId);

    /** 统计非 system 消息数 */
    @Select("SELECT COUNT(*) FROM messages WHERE session_id = #{sessionId} AND role <> 'system'")
    int countBySessionId(@Param("sessionId") String sessionId);

    /** P1-6：统计该会话中 ask_user_choice 的下发次数 */
    @Select("SELECT COUNT(*) FROM (" +
            "  SELECT 1 FROM messages " +
            "  WHERE session_id = #{sessionId} AND role = 'assistant' AND tool_calls IS NOT NULL" +
            "    AND JSON_SEARCH(tool_calls, 'one', 'ask_user_choice', NULL, '$[*].function.name') IS NOT NULL" +
            ") t")
    int countInteractiveToolCalls(@Param("sessionId") String sessionId);

    /** P-修复：判断某 tool_call_id 是否来自该 session 的 assistant(tool_calls) */
    @Select("SELECT COUNT(*) FROM messages " +
            "WHERE session_id = #{sessionId} AND role = 'assistant' AND tool_calls IS NOT NULL" +
            "  AND JSON_SEARCH(tool_calls, 'one', #{toolCallId}, NULL, '$[*].id') IS NOT NULL")
    int countAssistantToolCall(@Param("sessionId") String sessionId,
                               @Param("toolCallId") String toolCallId);

    /** P3-15：续点时定位最近的「已回答」交互式工具对，返回 toolId / interactiveId */
    @Select("SELECT id, tool_call_id AS toolCallId FROM messages " +
            "WHERE session_id = #{sessionId} AND role = 'tool' " +
            "  AND tool_call_id IN (" +
            "    SELECT JSON_UNQUOTE(JSON_EXTRACT(jt.id, '$')) FROM messages m " +
            "    CROSS JOIN JSON_TABLE(JSON_EXTRACT(m.tool_calls, '$'), '$[*]' " +
            "      COLUMNS (id VARCHAR(64) PATH '$.id', " +
            "               name VARCHAR(64) PATH '$.function.name')) AS jt " +
            "    WHERE m.session_id = #{sessionId} AND m.role = 'assistant' " +
            "      AND JSON_EXTRACT(m.tool_calls, '$') IS NOT NULL" +
            "  ) " +
            "ORDER BY id DESC LIMIT 1")
    Map<String, Object> findLastAnsweredTool(@Param("sessionId") String sessionId);

    /** P-修复：用 tool_call_id 定位 tool 消息，更新 content（resume 时把占位改成用户选择） */
    @Update("UPDATE messages " +
            "SET content = #{newContent}, created_at = #{now} " +
            "WHERE session_id = #{sessionId} AND role = 'tool' AND tool_call_id = #{toolCallId}")
    int updateToolContentByCallId(@Param("sessionId") String sessionId,
                                  @Param("toolCallId") String toolCallId,
                                  @Param("newContent") String newContent,
                                  @Param("now") Long now);

    /** P3-15：按 id 删除单条消息（undo 场景） */
    @Delete("DELETE FROM messages WHERE id = #{messageId}")
    int deleteById(@Param("messageId") Integer messageId);
}
