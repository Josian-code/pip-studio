package com.pip.studio.module.publish.service.fixture;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformProtocolCredentialReadDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.AccountProtocolCredentialService;
import com.pip.studio.module.external.publish.model.dto.PlatformProtocolTargetDTO;
import com.pip.studio.module.external.publish.testecho.client.TestEchoProtocolClient;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO;
import com.pip.studio.module.publish.service.PublishMediaManifestValidationService;
import com.pip.studio.module.publish.service.PublishProtocolExecutionService;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutor;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;

import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** 测试类路径的 configured 执行器，复用真实 Owner 与 HTTP 协议，不合成回执。 */
public final class TestEchoDeliveryExecutor implements PublishDeliveryExecutor {
    /** 与代码声明相同的精确适配器键和版本，不包含平台身份集合。 */
    private static final String ADAPTER = "test_echo_adapter";
    private static final int ADAPTER_VERSION = 1;
    private final ObjectMapper mapper;
    private final AccountProtocolCredentialService credentials;
    private final PublishProtocolExecutionService protocolExecution;
    private final ImmutableImageService images;
    private final TestEchoProtocolClient client;
    private final int supportedVersion;
    private final AtomicInteger reportedVersion;
    private final AtomicReference<DeliveryGate> gate = new AtomicReference<>();
    /** 隔离Worker门闩有限等待，单位秒；不能无限占住原租约。 */
    private static final Duration GATE_WAIT = Duration.ofSeconds(30);

    TestEchoDeliveryExecutor(ObjectMapper mapper, AccountProtocolCredentialService credentials,
            PublishProtocolExecutionService protocolExecution, ImmutableImageService images, TestEchoProtocolClient client) {
        this(mapper, credentials, protocolExecution, images, client, ADAPTER_VERSION);
    }

    /** 测试上下文启动时声明真正实现的版本，原协议与出站资格守卫保持一致。 */
    TestEchoDeliveryExecutor(ObjectMapper mapper, AccountProtocolCredentialService credentials,
            PublishProtocolExecutionService protocolExecution, ImmutableImageService images, TestEchoProtocolClient client,
            int supportedVersion) {
        if (supportedVersion < 1 || supportedVersion > 2) throw new IllegalArgumentException("Unsupported test adapter version");
        this.mapper = mapper;
        this.credentials = credentials;
        this.protocolExecution = protocolExecution;
        this.images = images;
        this.client = client;
        this.supportedVersion = supportedVersion;
        this.reportedVersion = new AtomicInteger(supportedVersion);
    }

    @Override public String adapterKey() { return ADAPTER; }
    @Override public int adapterVersion() { return reportedVersion.get(); }
    @Override public boolean supportsScene(PlatformSceneRefDTO scene) { return TestEchoProtocolConfiguration.sceneSupported(scene); }

    @Override
    public boolean supports(PublishDeliveryRequestDTO request) {
        return request != null && ADAPTER.equals(request.adapterKey())
                && "richArticle".equals(request.presentationSubtype())
                && CreationContentTypeEnum.ARTICLE.getValue().equals(request.contentType())
                && PlatformDeliveryActionEnum.SAVE_DRAFT.getValue().equals(request.actionType())
                && request.executionSnapshot() != null && request.executionSnapshot().bindingSnapshot() != null
                && TestEchoProtocolClient.PROTOCOL_KEY.equals(request.executionSnapshot().bindingSnapshot().protocolKey())
                && request.executionSnapshot().adapterVersion() == supportedVersion;
    }

    /** 只在本测试类路径模拟错版 Worker，原执行和资格校验保持真实实现。 */
    void reportAdapterVersionForTest(int version) {
        if (version < 1) throw new IllegalArgumentException("Adapter version must be positive");
        reportedVersion.set(version);
    }

    enum GateStage { BEFORE_FIRST_CALL, AFTER_FIRST_MEDIA }

    DeliveryGate armGate(GateStage stage, Long workspaceId, Long accountId, Long packageVersionId) {
        var next = new DeliveryGate(stage, workspaceId, accountId, packageVersionId);
        if (!gate.compareAndSet(null, next)) throw new IllegalStateException("A delivery gate is already armed");
        return next;
    }

    void clearGate(DeliveryGate original) {
        original.release();
        gate.compareAndSet(original, null);
    }

    private void awaitGate(GateStage stage, PublishDeliveryRequestDTO request) throws InterruptedException {
        var current = gate.get();
        if (current != null && current.matches(stage, request) && current.arrived.compareAndSet(false, true)) {
            current.reached.countDown();
            if (!current.resume.await(GATE_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("Isolated delivery gate was not released");
            }
        }
    }

    static final class DeliveryGate {
        private final GateStage stage;
        private final Long workspaceId;
        private final Long accountId;
        private final Long packageVersionId;
        private final AtomicBoolean arrived = new AtomicBoolean();
        private final CountDownLatch reached = new CountDownLatch(1);
        private final CountDownLatch resume = new CountDownLatch(1);

        private DeliveryGate(GateStage stage, Long workspaceId, Long accountId, Long packageVersionId) {
            this.stage = Objects.requireNonNull(stage);
            this.workspaceId = Objects.requireNonNull(workspaceId);
            this.accountId = Objects.requireNonNull(accountId);
            this.packageVersionId = Objects.requireNonNull(packageVersionId);
        }

        private boolean matches(GateStage expected, PublishDeliveryRequestDTO request) {
            return stage == expected && Objects.equals(workspaceId, request.workspaceId())
                    && Objects.equals(accountId, request.platformAccountId())
                    && Objects.equals(packageVersionId, request.packageVersionId());
        }

        void awaitReached(Duration timeout) throws InterruptedException {
            if (!reached.await(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("Original Worker did not reach the isolated delivery stage");
            }
        }

        void release() { resume.countDown(); }
    }

    @Override
    public PublishDeliveryResultDTO execute(PublishDeliveryRequestDTO request, Runnable beforeExternalCall,
            Runnable beforeExternalEffect) throws Exception {
        if (!supports(request) || beforeExternalCall == null || beforeExternalEffect == null
                || request.idempotencyKey() == null || request.idempotencyKey().isBlank()) throw invalid();
        awaitGate(GateStage.BEFORE_FIRST_CALL, request);
        beforeExternalCall.run();
        var snapshot = request.executionSnapshot();
        var target = protocolExecution.target(snapshot);
        var context = WorkspaceRequestContext.builder().workspaceId(request.workspaceId())
                .operatorUserId(request.operatorUserId()).build();
        var credential = credentials.readForDelivery(context, new PlatformProtocolCredentialReadDTO(request.platformAccountId(),
                snapshot.identityVersion(), snapshot.authVersion(), snapshot.credentialVersion(), snapshot.bindingSnapshot()));
        if (target == null || !Objects.equals(credential.bindingHash(), snapshot.bindingSnapshot().bindingHash())
                || !Objects.equals(credential.endpointProfileHash(), target.descriptor().endpointProfileHash())) throw invalid();
        var fields = mapper.readTree(request.payloadJson()).path("fields");
        var manifest = mapper.readTree(request.mediaManifestJson());
        if (!fields.isObject() || !fields.path("title").isTextual() || !fields.path("content").isTextual()
                || manifest == null || !manifest.isObject()) throw invalid();
        if (!manifest.isEmpty() && (!manifest.path("schemaVersion").isIntegralNumber()
                || manifest.path("schemaVersion").intValue() != PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION)) throw invalid();
        var names = manifest.fieldNames();
        while (names.hasNext()) if (!Set.of("schemaVersion", "cover", "inlineImages").contains(names.next())) throw invalid();
        var media = new ArrayList<TestEchoProtocolClient.MediaRef>();
        for (String role : List.of("cover", "inlineImages")) {
            if (!manifest.has(role)) continue;
            var entries = manifest.path(role);
            if (!entries.isArray()) throw invalid();
            for (JsonNode item : entries) {
                if (!item.isObject() || item.size() != 6 || !item.path("assetId").isIntegralNumber()
                        || !item.path("assetId").canConvertToLong() || item.path("assetId").longValue() <= 0
                        || !item.path("checksum").isTextual()) throw invalid();
                var delivery = images.materializeForDelivery(context, item.path("assetId").longValue(), item.path("checksum").textValue());
                try {
                    var original = delivery.image();
                    if (!Objects.equals(original.contentType(), item.path("contentType").asText())
                            || original.sizeBytes() != item.path("sizeBytes").asLong(-1)
                            || original.width() != item.path("width").asInt(-1)
                            || original.height() != item.path("height").asInt(-1)) throw invalid();
                    requireTarget(request, target);
                    beforeExternalEffect.run();
                    String ref = client.upload(target, credential, original.assetId(), original.checksum(),
                            original.contentType(), Files.readAllBytes(delivery.path()), request.idempotencyKey() + ":" + role + ":" + media.size());
                    media.add(new TestEchoProtocolClient.MediaRef(role, ref));
                    awaitGate(GateStage.AFTER_FIRST_MEDIA, request);
                } finally {
                    images.releaseDeliveryFile(delivery.path());
                }
            }
        }
        requireTarget(request, target);
        beforeExternalEffect.run();
        var result = client.submit(target, credential, fields, media, request.idempotencyKey());
        return new PublishDeliveryResultDTO(result.saved(), false, "submit",
                result.saved() ? "隔离供应商已保存草稿" : "隔离供应商明确拒绝", result.draftRef(),
                mapper.createObjectNode().put("status", result.saved() ? "savedDraft" : "rejected")
                        .put("draftRef", result.draftRef()).toString());
    }

    private void requireTarget(PublishDeliveryRequestDTO request, PlatformProtocolTargetDTO original) {
        if (!Objects.equals(original, protocolExecution.target(request.executionSnapshot()))) throw invalid();
    }

    private BusinessException invalid() { return new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID); }
}
