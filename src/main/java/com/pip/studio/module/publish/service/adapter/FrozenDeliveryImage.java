package com.pip.studio.module.publish.service.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.material.model.dto.ImmutableImageDeliveryDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;

/** 从当前空间物化原图，逐项对照冻结证据，失败时释放临时文件。 */
final class FrozenDeliveryImage {
    private FrozenDeliveryImage() {}

    static ImmutableImageDeliveryDTO read(ImmutableImageService immutableImageService,
            PublishDeliveryRequestDTO request, JsonNode item) {
        if (item == null || !item.isObject() || item.size() != 6 || !item.path("assetId").isIntegralNumber()
                || !item.path("assetId").canConvertToLong() || item.path("assetId").longValue() <= 0
                || !item.path("checksum").isTextual()) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var context = WorkspaceRequestContext.builder().workspaceId(request.workspaceId())
                .operatorUserId(request.operatorUserId()).build();
        var result = immutableImageService.materializeForDelivery(context,
                item.path("assetId").longValue(), item.path("checksum").textValue());
        var image = result.image();
        if (!request.workspaceId().equals(image.workspaceId()) || image.assetId() != item.path("assetId").longValue()
                || !image.checksum().equals(item.path("checksum").textValue())
                || !item.path("sizeBytes").isIntegralNumber() || !item.path("sizeBytes").canConvertToLong()
                || !item.path("width").isIntegralNumber() || !item.path("width").canConvertToInt()
                || !item.path("height").isIntegralNumber() || !item.path("height").canConvertToInt()
                || !image.contentType().equals(item.path("contentType").asText())
                || image.sizeBytes() != item.path("sizeBytes").asLong(-1)
                || image.width() != item.path("width").asInt(-1)
                || image.height() != item.path("height").asInt(-1)) {
            immutableImageService.releaseDeliveryFile(result.path());
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID, "发布图片原字节或规格已改变");
        }
        return result;
    }
}
