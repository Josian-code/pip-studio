package com.pip.studio.module.ai.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.enums.ModelMeteringReasonEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ModelStepMeteringResultDTO;
import com.pip.studio.module.billing.model.dto.QuotaImageReceiptDTO;
import com.pip.studio.module.billing.model.dto.QuotaStepDispatchDTO;
import com.pip.studio.module.billing.model.dto.QuotaStepSettlementDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallEvidenceDTO;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Objects;

/** 图片固定单价核算；完整单张原图归档才结算，失败/含糊观测不按零额度结算。 */
@Service
@RequiredArgsConstructor
public class ImageModelMeteringService {
    /** 图片步骤固定一张，不以 token 或返回数组长度推算费用。 */
    private static final BigDecimal SINGLE_IMAGE = BigDecimal.ONE;
    /** 与账本、固定价格契约一致的计量单位。 */
    private static final String IMAGE_UNIT = "image";

    private final ManagedModelPolicyService policyService;
    private final CreationQuotaService quotaService;
    private final Validator validator;

    /**
     * 先提交原调用证据再独立核算；响应不完整或素材归档失败时保留步骤占用。
     *
     * @param dispatch 原步骤一次性调用凭证
     * @param policyId 原冻结图片策略 ID
     * @param configurationHash 原模型和价格摘要
     * @param inputHash 单图步骤摘要
     * @param referenceQuotaUnits 原参考图编辑步骤的冻结额度；纯文本生图为空
     * @param evidence 本地 HTTP 观测，不包含原始图片字节
     * @param image 已归档不可变资产；发送失败时为空
     * @return 原回执计量状态，不授予重发模型的许可
     */
    @Transactional(propagation = Propagation.NEVER)
    public ModelStepMeteringResultDTO recordAndSettle(QuotaStepDispatchDTO dispatch, Long policyId,
            String configurationHash, String inputHash, BigDecimal referenceQuotaUnits,
            ManagedImageCallEvidenceDTO evidence, ImmutableImageRefDTO image) {
        var receipt = new QuotaImageReceiptDTO(policyId, configurationHash, inputHash, evidence,
                image == null ? null : image.assetId(), image == null ? null : image.checksum(), referenceQuotaUnits);
        quotaService.recordImageReceipt(dispatch, receipt);
        return settleRecorded(dispatch);
    }

    /**
     * 只从已持久化回执继续原价格核算；不重新生成图片，原策略停用后也不抹去费用。
     *
     * @param dispatch 原调用凭证
     * @return 成功固定一张的结算或待核对占用
     */
    @Transactional(propagation = Propagation.NEVER)
    public ModelStepMeteringResultDTO settleRecorded(QuotaStepDispatchDTO dispatch) {
        var receipt = quotaService.imageReceipt(dispatch);
        if (receipt == null) {
            throw new BusinessException(Code.MODEL_METERING_INVALID);
        }
        var policy = policyService.detail(receipt.policyId());
        if (!Objects.equals(policy.configurationHash(), receipt.configurationHash())
                || policy.role() != CreationModelRoleEnum.IMAGE || policy.protocol() != ModelConnectionProtocolEnum.IMAGE_OPENAI
                || policy.spec().imagePrice() == null || !validator.validate(policy.spec()).isEmpty()) {
            return unknown(dispatch, ModelMeteringReasonEnum.PRICE_UNAVAILABLE);
        }
        var price = policy.spec().imagePrice();
        if (receipt.referenceQuotaUnits() != null && (price.schemaVersion() != 2
                || price.referenceQuotaUnitsPerImage() == null
                || price.referenceQuotaUnitsPerImage().compareTo(receipt.referenceQuotaUnits()) != 0)) {
            return unknown(dispatch, ModelMeteringReasonEnum.PRICE_UNAVAILABLE);
        }
        var evidence = receipt.evidence();
        if (evidence == null || evidence.callStatus() != ModelCallObservationStatusEnum.RETURNED) {
            return unknown(dispatch, ModelMeteringReasonEnum.INTERRUPTED);
        }
        if (!evidence.completeResponseObserved() || evidence.responseHash() == null
                || evidence.imageHash() == null || evidence.imageBytes() == null
                || receipt.assetId() == null || !Objects.equals(receipt.assetChecksum(), evidence.imageHash())) {
            return unknown(dispatch, ModelMeteringReasonEnum.INCOMPLETE_RESPONSE);
        }
        String hash = quotaService.recordImageReceipt(dispatch, receipt);
        var settled = quotaService.settle(dispatch, new QuotaStepSettlementDTO(
                receipt.referenceQuotaUnits() == null ? price.quotaUnitsPerImage() : receipt.referenceQuotaUnits(),
                SINGLE_IMAGE, IMAGE_UNIT, hash));
        return new ModelStepMeteringResultDTO(ModelMeteringReasonEnum.CALCULABLE, settled);
    }

    private ModelStepMeteringResultDTO unknown(QuotaStepDispatchDTO dispatch, ModelMeteringReasonEnum reason) {
        return new ModelStepMeteringResultDTO(reason, quotaService.markUnknown(dispatch));
    }
}
