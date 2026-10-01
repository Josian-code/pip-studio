package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformRuleBundle;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 场景规则版本持久化入口。 */
@Mapper
public interface TbPlatformRuleBundleMapper extends BaseMapper<TbPlatformRuleBundle> {
    /** 证据绑定期间共享锁定完整规则，避免将旧查阅结果记到后来的草稿版本。 */
    TbPlatformRuleBundle lockEvidenceRule(@Param("ruleBundleId") Long ruleBundleId);

    /** 治理转移持有排他行锁，避免同一规则的并发审批请求交叉。 */
    TbPlatformRuleBundle lockForGovernance(@Param("ruleBundleId") Long ruleBundleId);

    /** 原草稿 CAS 和规则摘要均仍一致时转入审核中，递增 CAS，不改动规则 JSON。 */
    int submitForReview(@Param("ruleBundleId") Long ruleBundleId,
                        @Param("sceneKey") String sceneKey,
                        @Param("ruleHash") String ruleHash,
                        @Param("expectedVersion") Long expectedVersion,
                        @Param("operatorId") Long operatorId,
                        @Param("draftStatus") String draftStatus,
                        @Param("reviewStatus") String reviewStatus);

    /** 仅在规则摘要、状态及 CAS 未变时推进生命周期；绝不改场景生效指针。 */
    int advanceGovernance(@Param("ruleBundleId") Long ruleBundleId,
                          @Param("sceneKey") String sceneKey,
                          @Param("ruleHash") String ruleHash,
                          @Param("expectedVersion") Long expectedVersion,
                          @Param("operatorId") Long operatorId,
                          @Param("beforeStatus") String beforeStatus,
                          @Param("afterStatus") String afterStatus);

    /** 只在期望版本仍为草稿时更新内容，状态和版本均由数据库条件保护。 */
    int updateDraft(@Param("row") TbPlatformRuleBundle row,
                    @Param("expectedVersion") Long expectedVersion,
                    @Param("draftStatus") String draftStatus);
}
