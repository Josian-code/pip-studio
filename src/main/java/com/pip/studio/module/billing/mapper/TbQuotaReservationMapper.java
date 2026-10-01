package com.pip.studio.module.billing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.billing.entity.TbQuotaReservation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * Command 额度预占表 Mapper。
 */
@Mapper
public interface TbQuotaReservationMapper extends BaseMapper<TbQuotaReservation> {
    /** 在钱包锁之后锁定创作预算，保持所有写路径相同锁顺序。 */
    TbQuotaReservation lockBudget(@Param("workspaceId") Long workspaceId, @Param("reservationId") Long reservationId);

    /** 只更新预算数额和状态，不改变原始确认绑定。 */
    int updateBudget(@Param("row") TbQuotaReservation row, @Param("expectedVersion") Long expectedVersion);
}
