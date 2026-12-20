package com.pip.studio.module.operation.mapper;

import com.pip.studio.module.operation.model.dto.AnalyticsQueryDTO;
import com.pip.studio.module.operation.model.dto.AnalyticsRowDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/** 按授权的身份版本和统计日查询有效观测。 */
@Mapper
public interface OperationAnalyticsMapper {
    List<AnalyticsRowDTO> groups(@Param("q") AnalyticsQueryDTO query);
    List<AnalyticsRowDTO> versions(@Param("q") AnalyticsQueryDTO query, @Param("groups") List<Long> groups);
    List<AnalyticsRowDTO> accounts(@Param("q") AnalyticsQueryDTO query, @Param("publishedFrom") LocalDate publishedFrom);
    List<AnalyticsRowDTO> board(@Param("q") AnalyticsQueryDTO query, @Param("publishedFrom") LocalDate publishedFrom);
    List<AnalyticsRowDTO> publications(@Param("q") AnalyticsQueryDTO query,
            @Param("publishedFrom") LocalDate publishedFrom, @Param("publishedTo") LocalDate publishedTo,
            @Param("contentType") String contentType, @Param("category") String category);
    List<AnalyticsRowDTO> history(@Param("q") AnalyticsQueryDTO query, @Param("postId") long postId);
    List<AnalyticsRowDTO> reviews(@Param("q") AnalyticsQueryDTO query, @Param("postId") long postId);
    AnalyticsRowDTO followers(@Param("q") AnalyticsQueryDTO query);
    List<AnalyticsRowDTO> batches(@Param("q") AnalyticsQueryDTO query);
}
