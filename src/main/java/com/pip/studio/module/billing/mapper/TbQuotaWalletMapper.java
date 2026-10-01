package com.pip.studio.module.billing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.billing.entity.TbQuotaWallet;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 工作空间额度钱包表 Mapper。
 */
@Mapper
public interface TbQuotaWalletMapper extends BaseMapper<TbQuotaWallet> {
    /** 短事务内锁定明确空间的钱包；不初始化、不授予额度。 */
    TbQuotaWallet lockWallet(@Param("workspaceId") Long workspaceId, @Param("walletId") Long walletId);

    /** 在行锁内按 CAS 更新预占和消耗，不改钱包总授予额度。 */
    int updateAmounts(@Param("row") TbQuotaWallet row, @Param("expectedVersion") Long expectedVersion);
}
