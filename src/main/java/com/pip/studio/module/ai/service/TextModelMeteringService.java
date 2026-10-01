package com.pip.studio.module.ai.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.enums.ModelMeteringReasonEnum;
import com.pip.studio.common.enums.ModelUsageEvidenceStatusEnum;
import com.pip.studio.common.enums.ModelUsageMetricEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ManagedModelPolicySnapshotDTO;
import com.pip.studio.module.ai.model.dto.ModelStepMeteringResultDTO;
import com.pip.studio.module.ai.model.dto.TextModelPriceCalculationDTO;
import com.pip.studio.module.billing.model.dto.QuotaStepDispatchDTO;
import com.pip.studio.module.billing.model.dto.QuotaStepSettlementDTO;
import com.pip.studio.module.billing.model.dto.QuotaTextReceiptDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.external.ai.model.dto.TextModelCallEvidenceDTO;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 文本价格核算与预算账本的衔接，不选择最新默认，不执行模型，不把异常或缺失回执计为免费。 */
@Service
@RequiredArgsConstructor
public class TextModelMeteringService {
    /** 只核算经过原始响应边界提取的标准格式，不能使用 SDK 补零结果。 */
    private static final String EVIDENCE_FORMAT = "openai-chat-response-v1";
    /** 单价以百万 token 为基数。 */
    private static final BigDecimal RATE_BASE = BigDecimal.valueOf(1_000_000);
    /** 与账本 numeric(18,4) 一致，整次费用相加后只向上舍入一次。 */
    private static final int AMOUNT_SCALE = 4;
    /** 账本的总精度上限。 */
    private static final int AMOUNT_PRECISION = 18;
    /** 供应商协议中明确结束当前文本生成的原因，不接受任意兼容网关自定义值。 */
    private static final Set<String> FINISH_REASONS = Set.of("stop", "length", "content_filter");
    /** 实际计量单位，独立于内部钱包单位 quotaUnit。 */
    private static final String TOKEN_UNIT = "token";

    private final ManagedModelPolicyService policyService;
    private final CreationQuotaService quotaService;
    private final Validator validator;

    /**
     * 按已读不可变策略核算真实非流式响应；纯计算，不验证当前调用权限或写账本。
     *
     * @param policy 原调用策略快照，价格属于其 configurationHash；停用不抹掉历史费用
     * @param evidence external 给出的终态证据，不得来自 HTTP 自报
     * @return 可核算费用或明确未知原因；不等于供应商货币账单
     */
    public TextModelPriceCalculationDTO calculate(ManagedModelPolicySnapshotDTO policy, TextModelCallEvidenceDTO evidence) {
        if (policy == null || policy.spec() == null || policy.spec().textPrice() == null
                || policy.protocol() != ModelConnectionProtocolEnum.TEXT_OPENAI
                || !validator.validate(policy.spec()).isEmpty()) {
            return unknown(ModelMeteringReasonEnum.PRICE_UNAVAILABLE);
        }
        if (evidence == null || !EVIDENCE_FORMAT.equals(evidence.format())) {
            return unknown(ModelMeteringReasonEnum.UNSUPPORTED_EVIDENCE);
        }
        if (evidence.callStatus() != ModelCallObservationStatusEnum.RETURNED) {
            return unknown(ModelMeteringReasonEnum.INTERRUPTED);
        }
        if (!evidence.completeResponseObserved() || !evidence.finishObserved()
                || evidence.providerResponseId() == null || evidence.providerResponseId().isBlank()
                || evidence.finishReason() == null
                || !FINISH_REASONS.contains(evidence.finishReason())) {
            return unknown(ModelMeteringReasonEnum.INCOMPLETE_RESPONSE);
        }
        if (evidence.usageStatus() != ModelUsageEvidenceStatusEnum.REPORTED) {
            return unknown(ModelMeteringReasonEnum.MISSING_USAGE);
        }
        var price = policy.spec().textPrice();
        if (evidence.responseModel() == null || !price.responseModels().contains(evidence.responseModel())) {
            return unknown(ModelMeteringReasonEnum.MODEL_MISMATCH);
        }
        Map<ModelUsageMetricEnum, Long> units = evidence.units();
        Long input = units.get(ModelUsageMetricEnum.INPUT);
        Long output = units.get(ModelUsageMetricEnum.OUTPUT);
        Long total = units.get(ModelUsageMetricEnum.TOTAL);
        Long cached = units.get(ModelUsageMetricEnum.CACHED_INPUT);
        if (input == null || output == null || total == null
                || (price.cachedInputUnitsPerMillion() != null && cached == null)) {
            return unknown(ModelMeteringReasonEnum.MISSING_COUNTERS);
        }
        try {
            if (units.values().stream().anyMatch(value -> value == null || value < 0)
                    || Math.addExact(input, output) != total
                    || (cached != null && cached > input)
                    || units.getOrDefault(ModelUsageMetricEnum.REASONING_OUTPUT, 0L) > output
                    || units.getOrDefault(ModelUsageMetricEnum.ACCEPTED_PREDICTION, 0L) > output
                    || units.getOrDefault(ModelUsageMetricEnum.REJECTED_PREDICTION, 0L) > output) {
                return unknown(ModelMeteringReasonEnum.INVALID_COUNTERS);
            }
            if (units.getOrDefault(ModelUsageMetricEnum.AUDIO_INPUT, 0L) > 0
                    || units.getOrDefault(ModelUsageMetricEnum.AUDIO_OUTPUT, 0L) > 0) {
                return unknown(ModelMeteringReasonEnum.UNSUPPORTED_MEDIA);
            }
            BigDecimal inputCost;
            if (price.cachedInputUnitsPerMillion() == null) {
                inputCost = price.inputUnitsPerMillion().multiply(BigDecimal.valueOf(input));
            } else {
                inputCost = price.inputUnitsPerMillion().multiply(BigDecimal.valueOf(input - cached))
                        .add(price.cachedInputUnitsPerMillion().multiply(BigDecimal.valueOf(cached)));
            }
            BigDecimal actual = inputCost.add(price.outputUnitsPerMillion().multiply(BigDecimal.valueOf(output)))
                    .divide(RATE_BASE, AMOUNT_SCALE, RoundingMode.CEILING);
            BigDecimal quantity = BigDecimal.valueOf(total).setScale(AMOUNT_SCALE);
            if (actual.precision() > AMOUNT_PRECISION || quantity.precision() > AMOUNT_PRECISION) {
                return unknown(ModelMeteringReasonEnum.AMOUNT_OUT_OF_RANGE);
            }
            return new TextModelPriceCalculationDTO(ModelMeteringReasonEnum.CALCULABLE, actual, quantity);
        } catch (ArithmeticException exception) {
            return unknown(ModelMeteringReasonEnum.AMOUNT_OUT_OF_RANGE);
        }
    }

    /**
     * 先持久化原调用回执，再按原策略结算；拒绝外围事务，防止核算失败将回执一并回滚。
     *
     * @param dispatch 原单次步骤凭证，不能据此重发
     * @param policyId 原调用策略 ID，不重新选择当前默认
     * @param configurationHash 原冻结模型/价格摘要
     * @param inputHash 原冻结步骤摘要，账本会再次校验
     * @param evidence 原调用终态观测，不含 Prompt、正文或秘密
     * @return 已记账或保留占用待核对的状态；出错时不能重试模型
     */
    @Transactional(propagation = Propagation.NEVER)
    public ModelStepMeteringResultDTO recordAndSettle(QuotaStepDispatchDTO dispatch, Long policyId,
            String configurationHash, String inputHash, TextModelCallEvidenceDTO evidence) {
        var receipt = new QuotaTextReceiptDTO(policyId, configurationHash, inputHash, evidence);
        quotaService.recordTextReceipt(dispatch, receipt);
        return settleRecorded(dispatch);
    }

    /**
     * 从已持久化回执恢复核算，不再调用模型；旧调用撤权或策略停用后仍允许归还已发生事实。
     *
     * @param dispatch 原单次步骤身份，读取和写账本均复查凭证
     * @return 幂等结算或待核对状态；令牌丢失的管理员恢复不属于本方法
     */
    @Transactional(propagation = Propagation.NEVER)
    public ModelStepMeteringResultDTO settleRecorded(QuotaStepDispatchDTO dispatch) {
        var receipt = quotaService.textReceipt(dispatch);
        if (receipt == null) {
            throw new BusinessException(Code.MODEL_METERING_INVALID);
        }
        var policy = policyService.detail(receipt.policyId());
        if (!Objects.equals(policy.configurationHash(), receipt.configurationHash())) {
            throw new BusinessException(Code.MODEL_METERING_INVALID);
        }
        var result = calculate(policy, receipt.evidence());
        if (result.reason() != ModelMeteringReasonEnum.CALCULABLE) {
            return new ModelStepMeteringResultDTO(result.reason(), quotaService.markUnknown(dispatch));
        }
        String evidenceHash = quotaService.recordTextReceipt(dispatch, receipt);
        var settled = quotaService.settle(dispatch, new QuotaStepSettlementDTO(
                result.quotaUnits(), result.quantity(), TOKEN_UNIT, evidenceHash));
        return new ModelStepMeteringResultDTO(result.reason(), settled);
    }

    private TextModelPriceCalculationDTO unknown(ModelMeteringReasonEnum reason) {
        return new TextModelPriceCalculationDTO(reason, null, null);
    }
}
