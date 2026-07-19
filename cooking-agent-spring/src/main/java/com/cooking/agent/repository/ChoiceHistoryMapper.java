package com.cooking.agent.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cooking.agent.repository.entity.ChoiceHistory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface ChoiceHistoryMapper extends BaseMapper<ChoiceHistory> {

    /** 统计某类别下某选项的累计被选次数 */
    @Select("SELECT COUNT(*) AS cnt FROM user_choice_history " +
            "WHERE category = #{category} AND `option` = #{option}")
    long countByCategoryAndOption(@Param("category") String category,
                                  @Param("option") String option);

    /** 取最近 N 天内某类别下选过的所有选项 + 次数（用于偏好 prompt） */
    @Select("SELECT `option` AS opt, COUNT(*) AS cnt FROM user_choice_history " +
            "WHERE category = #{category} AND chosen_at >= #{since} " +
            "GROUP BY `option` ORDER BY cnt DESC LIMIT #{limit}")
    List<Map<String, Object>> topOptionsByCategory(@Param("category") String category,
                                                   @Param("since") Long since,
                                                   @Param("limit") int limit);
}
