package com.cooking.agent.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cooking.agent.repository.entity.Session;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SessionMapper extends BaseMapper<Session> {

    /** 列出所有会话，按更新时间倒序 */
    @Select("SELECT * FROM sessions ORDER BY updated_at DESC")
    java.util.List<Session> findAllOrdered();

    /** 更新 title */
    @Update("UPDATE sessions SET title = #{title}, updated_at = #{now} WHERE id = #{id}")
    int updateTitle(@Param("id") String id, @Param("title") String title, @Param("now") Long now);

    /** 刷新 updated_at */
    @Update("UPDATE sessions SET updated_at = #{now} WHERE id = #{id}")
    int touch(@Param("id") String id, @Param("now") Long now);

    /** 写入/覆盖 pending_interactive（JSON 数组） */
    @Update("UPDATE sessions SET pending_interactive = #{pending}, updated_at = #{now} WHERE id = #{id}")
    int setPendingInteractive(@Param("id") String id,
                              @Param("pending") String pendingJson,
                              @Param("now") Long now);

    /** 清除 pending_interactive */
    @Update("UPDATE sessions SET pending_interactive = NULL, updated_at = #{now} WHERE id = #{id}")
    int clearPendingInteractive(@Param("id") String id, @Param("now") Long now);
}
