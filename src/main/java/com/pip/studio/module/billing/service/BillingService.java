package com.pip.studio.module.billing.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.billing.entity.TbQuotaReservation;
import com.pip.studio.module.billing.mapper.TbQuotaReservationMapper;
import com.pip.studio.module.billing.entity.TbQuotaWallet;
import com.pip.studio.module.billing.mapper.TbQuotaWalletMapper;
import com.pip.studio.module.billing.entity.TbUsageLedger;
import com.pip.studio.module.billing.mapper.TbUsageLedgerMapper;
import com.pip.studio.module.billing.entity.TbUsageRecord;
import com.pip.studio.module.billing.mapper.TbUsageRecordMapper;
import com.pip.studio.module.billing.model.dto.QuotaReservationRefDTO;
import com.pip.studio.module.billing.model.dto.UsageRecordRefDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.service.CommandReferenceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentCommandTypeEnum;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * MVP 成本治理用例服务。
 */
@Service
@RequiredArgsConstructor
public class BillingService {

    private static final String DEFAULT_WALLET_TYPE = "freeMvp";
    private static final String DEFAULT_CURRENCY = "quotaUnit";
    private static final BigDecimal DEFAULT_FREE_UNITS = units("1000000");
    private static final BigDecimal ZERO = units("0");
    private static final JsonNodeFactory JSON_NODE_FACTORY = JsonNodeFactory.instance;
    /** 旧贴图规划在原用量表中的类型和来源标记。 */
    private static final String STICKER_PLAN_USAGE_TYPE = "stickerPostPlanning";
    private static final String STICKER_PLAN_USAGE_SOURCE = "sticker.plan";
    /** 旧贴图单张生图在原用量表中的类型和来源标记。 */
    private static final String STICKER_IMAGE_USAGE_TYPE = "stickerImageGeneration";
    private static final String STICKER_IMAGE_USAGE_SOURCE = "sticker.image.generate";

    private final TbQuotaWalletMapper quotaWalletMapper;
    private final TbQuotaReservationMapper quotaReservationMapper;
    private final TbUsageRecordMapper usageRecordMapper;
    private final TbUsageLedgerMapper usageLedgerMapper;
    private final CommandReferenceService commandReferenceService;
    private final WorkspaceService workspaceService;

    /**
     * 只读核对原操作者贴图规划用量记录，最多报告两条；零条不能推断模型未收费。
     * @param context 当前空间及操作者
     * @param commandId 原贴图规划命令
     * @return 发现的用量记录数，二表示至少两条
     */
    public int legacyStickerPlanUsageCountAtLeast(WorkspaceRequestContext context, Long commandId) {
        return legacyStickerUsageCountAtLeast(context, commandId, STICKER_PLAN_USAGE_TYPE, STICKER_PLAN_USAGE_SOURCE);
    }

    /**
     * 只读核对原操作者单张贴图生图用量，最多报告两条；零条不能推断供应商未计费。
     * @param context 当前空间及操作者
     * @param commandId 原单张生图命令
     * @return 发现的用量记录数，二表示至少两条
     */
    public int legacyStickerImageUsageCountAtLeast(WorkspaceRequestContext context, Long commandId) {
        return legacyStickerUsageCountAtLeast(context, commandId, STICKER_IMAGE_USAGE_TYPE, STICKER_IMAGE_USAGE_SOURCE);
    }

    private int legacyStickerUsageCountAtLeast(WorkspaceRequestContext context, Long commandId,
            String usageType, String source) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null
                || commandId == null || commandId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.CONTENT_READ);
        var rows = usageRecordMapper.selectList(new LambdaQueryWrapper<TbUsageRecord>()
                .select(TbUsageRecord::getId)
                .eq(TbUsageRecord::getWorkspaceId, context.getWorkspaceId())
                .eq(TbUsageRecord::getCreateUserId, context.getOperatorUserId())
                .eq(TbUsageRecord::getCommandId, commandId)
                .eq(TbUsageRecord::getUsageCategory, "model")
                .eq(TbUsageRecord::getUsageType, usageType)
                .eq(TbUsageRecord::getSource, source)
                .last("limit 2"));
        return rows == null ? 0 : rows.size();
    }

    /**
     * 为 Command 创建 MVP 额度预占或免预占记录。
     *
     * @param context 工作空间上下文
     * @param command Command 请求
     * @return 额度预占记录
     */
    public QuotaReservationRefDTO reserveForCommand(WorkspaceRequestContext context, CommandRefDTO command) {
        if (context == null || command == null || command.workspaceId() == null || command.commandId() == null) {
            return null;
        }
        if (BudgetedGenerationTypeEnum.isCommand(command.commandType())) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        TbQuotaReservation existing = findReservation(command.workspaceId(), command.commandId());
        if (existing != null) {
            return toQuotaReservationRef(existing);
        }
        TbQuotaWallet wallet = ensureDefaultWallet(context);
        BigDecimal estimatedUnits = estimateCommandUnits(command.commandType());
        boolean exempted = estimatedUnits.compareTo(ZERO) <= 0;

        TbQuotaReservation reservation = new TbQuotaReservation();
        reservation.setWorkspaceId(command.workspaceId());
        reservation.setCommandId(command.commandId());
        reservation.setWalletId(wallet.getId());
        reservation.setReservationType("commandEstimate");
        reservation.setEstimatedUnits(estimatedUnits);
        reservation.setReservedUnits(exempted ? ZERO : estimatedUnits);
        reservation.setExempted(exempted);
        reservation.setExemptionReason(exempted ? "noEstimatedCost" : "");
        reservation.setStatus(exempted ? "exempted" : "reserved");
        reservation.setTraceId(blankDefault(command.traceId(), context.getTraceId()));
        reservation.setMetaJson(reservationMeta(command).toString());
        reservation.setCreateUserId(operatorUserId(context));
        reservation.setUpdateUserId(operatorUserId(context));
        quotaReservationMapper.insert(reservation);

        if (!exempted) {
            wallet.setReservedUnits(units(wallet.getReservedUnits()).add(estimatedUnits));
            wallet.setUpdateUserId(operatorUserId(context));
            quotaWalletMapper.updateById(wallet);
        }

        TbUsageRecord usageRecord = recordReservationUsage(context, command, reservation);
        recordLedger(context, wallet, reservation, usageRecord, exempted);
        return toQuotaReservationRef(reservation);
    }

    /**
     * 记录模型、图片、发布等高成本动作的实际用量。
     *
     * @param context            工作空间上下文
     * @param commandId          Command ID，可为空
     * @param jobId              Job ID，可为空
     * @param usageCategory      用量分类
     * @param usageType          用量类型
     * @param provider           供应商
     * @param modelName          模型名
     * @param unit               计量单位
     * @param quantity           用量数量
     * @param estimatedCostUnits 预估成本额度
     * @param actualCostUnits    实际成本额度
     * @param source             来源
     * @param payload            业务摘要 JSON
     * @param traceId            Trace ID
     * @return 用量记录引用快照；参数无效时返回 null
     */
    public UsageRecordRefDTO recordActualUsage(
            WorkspaceRequestContext context,
            Long commandId,
            Long jobId,
            String usageCategory,
            String usageType,
            String provider,
            String modelName,
            String unit,
            BigDecimal quantity,
            BigDecimal estimatedCostUnits,
            BigDecimal actualCostUnits,
            String source,
            JsonNode payload,
            String traceId
    ) {
        if (context == null || context.getWorkspaceId() == null) {
            return null;
        }
        CommandRefDTO command = findCommand(context.getWorkspaceId(), commandId);
        if (command != null && BudgetedGenerationTypeEnum.isCommand(command.commandType())) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        Long safeCommandId = command == null ? null : command.commandId();
        TbQuotaWallet wallet = ensureDefaultWallet(context);
        TbQuotaReservation reservation = resolveReservation(context, command);

        TbUsageRecord usageRecord = new TbUsageRecord();
        usageRecord.setWorkspaceId(context.getWorkspaceId());
        usageRecord.setCommandId(safeCommandId);
        usageRecord.setJobId(jobId == null ? 0L : jobId);
        usageRecord.setUsageCategory(blankDefault(usageCategory, ""));
        usageRecord.setUsageType(blankDefault(usageType, ""));
        usageRecord.setProvider(blankDefault(provider, ""));
        usageRecord.setModelName(blankDefault(modelName, ""));
        usageRecord.setUnit(blankDefault(unit, DEFAULT_CURRENCY));
        usageRecord.setQuantity(units(quantity));
        usageRecord.setEstimatedCostUnits(units(estimatedCostUnits));
        usageRecord.setActualCostUnits(units(actualCostUnits));
        usageRecord.setSource(blankDefault(source, ""));
        usageRecord.setPayloadJson(payloadJson(payload));
        usageRecord.setTraceId(blankDefault(traceId, context.getTraceId()));
        usageRecord.setStatus("recorded");
        usageRecord.setMetaJson(actualUsageMeta(reservation).toString());
        usageRecord.setCreateUserId(operatorUserId(context));
        usageRecord.setUpdateUserId(operatorUserId(context));
        usageRecordMapper.insert(usageRecord);

        if (reservation != null) {
            wallet = quotaWalletMapper.selectById(reservation.getWalletId());
            if (wallet == null) {
                wallet = ensureDefaultWallet(context);
            }
            BigDecimal actualUnits = effectiveActualUnits(usageRecord);
            applyActualUsageToWallet(context, wallet, reservation, actualUnits);
            recordActualUsageLedger(context, wallet, reservation, usageRecord, actualUnits);
        }
        return toUsageRecordRef(usageRecord);
    }

    private TbQuotaWallet ensureDefaultWallet(WorkspaceRequestContext context) {
        TbQuotaWallet wallet = quotaWalletMapper.selectOne(new LambdaQueryWrapper<TbQuotaWallet>()
                .eq(TbQuotaWallet::getWorkspaceId, context.getWorkspaceId())
                .eq(TbQuotaWallet::getWalletType, DEFAULT_WALLET_TYPE)
                .last("limit 1"));
        if (wallet != null) {
            return wallet;
        }
        TbQuotaWallet created = new TbQuotaWallet();
        created.setWorkspaceId(context.getWorkspaceId());
        created.setWalletType(DEFAULT_WALLET_TYPE);
        created.setCurrency(DEFAULT_CURRENCY);
        created.setBalanceUnits(DEFAULT_FREE_UNITS);
        created.setReservedUnits(ZERO);
        created.setConsumedUnits(ZERO);
        created.setStatus("active");
        created.setMetaJson("{\"source\":\"mvpDefault\"}");
        created.setCreateUserId(operatorUserId(context));
        created.setUpdateUserId(operatorUserId(context));
        quotaWalletMapper.insert(created);
        return created;
    }

    private TbQuotaReservation findReservation(Long workspaceId, Long commandId) {
        return quotaReservationMapper.selectOne(new LambdaQueryWrapper<TbQuotaReservation>()
                .eq(TbQuotaReservation::getWorkspaceId, workspaceId)
                .eq(TbQuotaReservation::getCommandId, commandId)
                .eq(TbQuotaReservation::getReservationType, "commandEstimate")
                .last("limit 1"));
    }

    private CommandRefDTO findCommand(Long workspaceId, Long commandId) {
        return commandReferenceService.findCommandRef(workspaceId, commandId);
    }

    private TbQuotaReservation resolveReservation(WorkspaceRequestContext context, CommandRefDTO command) {
        if (command == null) {
            return null;
        }
        TbQuotaReservation reservation = findReservation(command.workspaceId(), command.commandId());
        if (reservation != null) {
            return reservation;
        }
        QuotaReservationRefDTO created = reserveForCommand(context, command);
        return created == null || created.quotaReservationId() == null ? null : quotaReservationMapper.selectById(created.quotaReservationId());
    }

    private QuotaReservationRefDTO toQuotaReservationRef(TbQuotaReservation reservation) {
        if (reservation == null || reservation.getId() == null) {
            return null;
        }
        return new QuotaReservationRefDTO(
                reservation.getId(),
                reservation.getWorkspaceId(),
                reservation.getCommandId(),
                reservation.getWalletId(),
                reservation.getReservationType(),
                reservation.getEstimatedUnits(),
                reservation.getReservedUnits(),
                reservation.getExempted(),
                reservation.getExemptionReason(),
                reservation.getStatus(),
                reservation.getReleasedTime(),
                reservation.getConsumedTime(),
                reservation.getTraceId(),
                reservation.getMetaJson(),
                reservation.getCreateTime(),
                reservation.getUpdateTime()
        );
    }

    private UsageRecordRefDTO toUsageRecordRef(TbUsageRecord usageRecord) {
        if (usageRecord == null || usageRecord.getId() == null) {
            return null;
        }
        return new UsageRecordRefDTO(
                usageRecord.getId(),
                usageRecord.getWorkspaceId(),
                usageRecord.getCommandId(),
                usageRecord.getJobId(),
                usageRecord.getUsageCategory(),
                usageRecord.getUsageType(),
                usageRecord.getActualCostUnits(),
                usageRecord.getStatus(),
                usageRecord.getTraceId(),
                usageRecord.getCreateTime()
        );
    }

    private TbUsageRecord recordReservationUsage(WorkspaceRequestContext context, CommandRefDTO command, TbQuotaReservation reservation) {
        TbUsageRecord usageRecord = new TbUsageRecord();
        usageRecord.setWorkspaceId(command.workspaceId());
        usageRecord.setCommandId(command.commandId());
        usageRecord.setJobId(0L);
        usageRecord.setUsageCategory("command");
        usageRecord.setUsageType("quotaEstimate");
        usageRecord.setProvider("");
        usageRecord.setModelName("");
        usageRecord.setUnit(DEFAULT_CURRENCY);
        usageRecord.setQuantity(BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP));
        usageRecord.setEstimatedCostUnits(units(reservation.getEstimatedUnits()));
        usageRecord.setActualCostUnits(ZERO);
        usageRecord.setSource("command.create");
        usageRecord.setPayloadJson(reservationMeta(command).toString());
        usageRecord.setTraceId(blankDefault(command.traceId(), context.getTraceId()));
        usageRecord.setStatus(Boolean.TRUE.equals(reservation.getExempted()) ? "exempted" : "estimated");
        usageRecord.setMetaJson("{}");
        usageRecord.setCreateUserId(operatorUserId(context));
        usageRecord.setUpdateUserId(operatorUserId(context));
        usageRecordMapper.insert(usageRecord);
        return usageRecord;
    }

    private void recordLedger(
            WorkspaceRequestContext context,
            TbQuotaWallet wallet,
            TbQuotaReservation reservation,
            TbUsageRecord usageRecord,
            boolean exempted
    ) {
        TbUsageLedger ledger = new TbUsageLedger();
        ledger.setWorkspaceId(reservation.getWorkspaceId());
        ledger.setCommandId(reservation.getCommandId());
        ledger.setUsageRecordId(usageRecord == null ? 0L : usageRecord.getId());
        ledger.setQuotaReservationId(reservation.getId());
        ledger.setWalletId(wallet.getId());
        ledger.setLedgerType(exempted ? "reservationExempted" : "reservationHold");
        ledger.setAmountUnits(exempted ? ZERO : units(reservation.getReservedUnits()));
        ledger.setBalanceAfterUnits(units(wallet.getBalanceUnits()).subtract(units(wallet.getReservedUnits())));
        ledger.setReason(exempted ? reservation.getExemptionReason() : "commandEstimate");
        ledger.setTraceId(blankDefault(reservation.getTraceId(), context.getTraceId()));
        ledger.setStatus("recorded");
        ledger.setMetaJson("{}");
        ledger.setCreateUserId(operatorUserId(context));
        ledger.setUpdateUserId(operatorUserId(context));
        usageLedgerMapper.insert(ledger);
    }

    private void applyActualUsageToWallet(WorkspaceRequestContext context, TbQuotaWallet wallet, TbQuotaReservation reservation, BigDecimal actualUnits) {
        if (wallet == null || actualUnits.compareTo(ZERO) <= 0) {
            return;
        }
        BigDecimal currentReservedUnits = units(wallet.getReservedUnits());
        BigDecimal reservationUnits = reservation == null || Boolean.TRUE.equals(reservation.getExempted()) ? ZERO : units(reservation.getReservedUnits());
        BigDecimal releasableUnits = currentReservedUnits.min(reservationUnits.min(actualUnits));
        wallet.setReservedUnits(currentReservedUnits.subtract(releasableUnits));
        wallet.setConsumedUnits(units(wallet.getConsumedUnits()).add(actualUnits));
        wallet.setUpdateUserId(operatorUserId(context));
        quotaWalletMapper.updateById(wallet);

        if (reservation != null && !Boolean.TRUE.equals(reservation.getExempted()) && "reserved".equals(reservation.getStatus())) {
            reservation.setStatus("consumed");
            reservation.setConsumedTime(LocalDateTime.now());
            reservation.setUpdateUserId(operatorUserId(context));
            quotaReservationMapper.updateById(reservation);
        }
    }

    private void recordActualUsageLedger(
            WorkspaceRequestContext context,
            TbQuotaWallet wallet,
            TbQuotaReservation reservation,
            TbUsageRecord usageRecord,
            BigDecimal actualUnits
    ) {
        TbUsageLedger ledger = new TbUsageLedger();
        ledger.setWorkspaceId(reservation.getWorkspaceId());
        ledger.setCommandId(reservation.getCommandId());
        ledger.setUsageRecordId(usageRecord.getId());
        ledger.setQuotaReservationId(reservation.getId());
        ledger.setWalletId(wallet.getId());
        ledger.setLedgerType("actualUsage");
        ledger.setAmountUnits(units(actualUnits));
        ledger.setBalanceAfterUnits(balanceAfter(wallet));
        ledger.setReason(blankDefault(usageRecord.getUsageType(), "actualUsage"));
        ledger.setTraceId(blankDefault(usageRecord.getTraceId(), context.getTraceId()));
        ledger.setStatus("recorded");
        ledger.setMetaJson("{}");
        ledger.setCreateUserId(operatorUserId(context));
        ledger.setUpdateUserId(operatorUserId(context));
        usageLedgerMapper.insert(ledger);
    }

    private ObjectNode reservationMeta(CommandRefDTO command) {
        ObjectNode meta = JSON_NODE_FACTORY.objectNode();
        meta.put("commandType", blankDefault(command.commandType(), ""));
        meta.put("commandSource", blankDefault(command.commandSource(), ""));
        meta.put("riskLevel", blankDefault(command.riskLevel(), ""));
        meta.put("policy", "mvpEstimateOnly");
        return meta;
    }

    private ObjectNode actualUsageMeta(TbQuotaReservation reservation) {
        ObjectNode meta = JSON_NODE_FACTORY.objectNode();
        meta.put("policy", "mvpActualUsageEstimate");
        meta.put("ledgerRecorded", reservation != null);
        if (reservation == null) {
            meta.put("ledgerSkippedReason", "commandReservationMissing");
        } else {
            meta.put("quotaReservationId", reservation.getId());
        }
        return meta;
    }

    private String payloadJson(JsonNode payload) {
        return payload == null || payload.isNull() || payload.isMissingNode() ? "{}" : payload.toString();
    }

    private BigDecimal effectiveActualUnits(TbUsageRecord usageRecord) {
        BigDecimal actual = units(usageRecord == null ? null : usageRecord.getActualCostUnits());
        if (actual.compareTo(ZERO) > 0) {
            return actual;
        }
        return units(usageRecord == null ? null : usageRecord.getEstimatedCostUnits());
    }

    private BigDecimal balanceAfter(TbQuotaWallet wallet) {
        return units(wallet.getBalanceUnits())
                .subtract(units(wallet.getReservedUnits()))
                .subtract(units(wallet.getConsumedUnits()));
    }

    private BigDecimal estimateCommandUnits(String commandType) {
        return switch (blankDefault(commandType, "")) {
            case "content.generate_article" -> units("120");
            case "content.generate_sticker_post" -> units("80");
            case "content.generate_media" -> units("150");
            case "content.quality_check" -> units("12");
            case "content.reduce_ai" -> units("60");
            case "content.humanize_article" -> units("60");
            case "inspiration.collect_hotspots" -> units("20");
            case "publish.prepare_package", "publish.create_wechat_draft" -> units("10");
            case "agent.chat" -> units("8");
            default -> ZERO;
        };
    }

    private static BigDecimal units(String value) {
        return new BigDecimal(value).setScale(6, RoundingMode.HALF_UP);
    }

    private static BigDecimal units(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(6, RoundingMode.HALF_UP);
    }

    private long operatorUserId(WorkspaceRequestContext context) {
        return context == null || context.getOperatorUserId() == null ? 0L : context.getOperatorUserId();
    }

    private String blankDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }
}
