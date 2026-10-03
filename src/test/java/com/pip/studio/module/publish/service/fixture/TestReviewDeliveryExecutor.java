package com.pip.studio.module.publish.service.fixture;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformProtocolCredentialReadDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.AccountProtocolCredentialService;
import com.pip.studio.module.external.publish.testreview.client.TestReviewProtocolClient;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO;
import com.pip.studio.module.publish.service.PublishMediaManifestValidationService;
import com.pip.studio.module.publish.service.PublishProtocolExecutionService;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutor;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Objects;

/** 异构投稿经真实凭据/素材Owner与受控协议；不合成连接、媒体或投稿回执。 */
@RequiredArgsConstructor
public final class TestReviewDeliveryExecutor implements PublishDeliveryExecutor {
    /** 测试适配器版本及身份，沿原声明。 */
    private static final String ADAPTER = "test_review_adapter";
    private static final int VERSION = 1;
    private final ObjectMapper mapper;
    private final AccountProtocolCredentialService credentials;
    private final PublishProtocolExecutionService execution;
    private final ImmutableImageService images;
    private final TestReviewProtocolClient protocol;

    @Override public String adapterKey() { return ADAPTER; }
    @Override public int adapterVersion() { return VERSION; }
    @Override public boolean supportsScene(PlatformSceneRefDTO scene) { return TestReviewProtocolConfiguration.sceneSupported(scene); }
    @Override public boolean supports(PublishDeliveryRequestDTO request) {
        return request != null && ADAPTER.equals(request.adapterKey()) && "test_review".equals(request.platformKey())
                && "image".equals(request.contentType()) && "imageGallery".equals(request.presentationSubtype())
                && "submit".equals(request.actionType()) && request.executionSnapshot() != null
                && request.executionSnapshot().adapterVersion() == VERSION
                && request.executionSnapshot().bindingSnapshot() != null
                && TestReviewProtocolClient.PROTOCOL_KEY.equals(request.executionSnapshot().bindingSnapshot().protocolKey());
    }

    @Override
    public PublishDeliveryResultDTO execute(PublishDeliveryRequestDTO request, Runnable callGuard, Runnable effectGuard) throws Exception {
        if (!supports(request) || callGuard == null || effectGuard == null || request.idempotencyKey() == null) throw invalid();
        callGuard.run();
        var snapshot = request.executionSnapshot();
        var target = execution.target(snapshot);
        var context = WorkspaceRequestContext.builder().workspaceId(request.workspaceId()).operatorUserId(request.operatorUserId()).build();
        var credential = credentials.readForDelivery(context, new PlatformProtocolCredentialReadDTO(request.platformAccountId(),
                snapshot.identityVersion(), snapshot.authVersion(), snapshot.credentialVersion(), snapshot.bindingSnapshot()));
        if (target == null || !Objects.equals(credential.endpointProfileHash(), target.descriptor().endpointProfileHash())) throw invalid();
        var fields = mapper.readTree(request.payloadJson()).path("fields");
        var manifest = mapper.readTree(request.mediaManifestJson());
        if (manifest == null || !manifest.path("schemaVersion").isIntegralNumber()
                || manifest.path("schemaVersion").intValue() != PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION
                || !manifest.path("images").isArray() || manifest.path("images").isEmpty()) throw invalid();
        var media = new ArrayList<String>();
        for (var item : manifest.path("images")) {
            if (!item.path("assetId").isIntegralNumber() || !item.path("assetId").canConvertToLong()
                    || !item.path("checksum").isTextual() || !"image/png".equals(item.path("contentType").asText())) throw invalid();
            var delivery = images.materializeForDelivery(context, item.path("assetId").longValue(), item.path("checksum").textValue());
            try {
                var original = delivery.image();
                if (!"image/png".equals(original.contentType()) || original.sizeBytes() != item.path("sizeBytes").asLong(-1)
                        || original.width() != item.path("width").asInt(-1) || original.height() != item.path("height").asInt(-1)
                        || !Objects.equals(target, execution.target(snapshot))) throw invalid();
                effectGuard.run();
                media.add(protocol.upload(target, credential, original.assetId(), original.checksum(),
                        Files.readAllBytes(delivery.path()), request.idempotencyKey() + ":media:" + media.size()));
            } finally { images.releaseDeliveryFile(delivery.path()); }
        }
        if (!Objects.equals(target, execution.target(snapshot))) throw invalid();
        effectGuard.run();
        String reference = protocol.submit(target, credential, fields, media, request.idempotencyKey());
        return new PublishDeliveryResultDTO(true, false, "submit", "隔离供应商已受理，审核结果须独立核对", reference,
                mapper.createObjectNode().put("submissionRef", reference).put("reviewStatus", "pending").toString());
    }

    private BusinessException invalid() { return new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID); }
}
