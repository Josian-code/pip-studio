package com.pip.studio.module.publish.service.fixture;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.PipStudioApplication;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.service.ContentRevisionService;
import com.pip.studio.module.external.publish.testecho.fixture.TestEchoSupplier;
import com.pip.studio.module.publish.model.form.PublishPackageVersionReprepareForm;
import com.pip.studio.module.publish.service.PublishPackagePreparationService;
import com.pip.studio.module.publish.service.PublishPlanConfirmationService;
import com.pip.studio.module.publish.service.PublishPlanService;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutorRegistry;
import com.pip.studio.module.publish.service.adapter.PublishPackageProjectorRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 显式隔离升级资产：同一真实Owner数据库/供应商，顺序关闭v1再启动v2，不运行或迁移目标库。 */
@Tag("ownerflow")
class PlatformConfiguredAdapterUpgradeIT {
    @Test
    @Timeout(180)
    void actualAdapterUpgradeRepreparesWithoutChangingOriginalContentOrMedia() throws Exception {
        var supplier = new AtomicReference<TestEchoSupplier>();
        java.util.function.Supplier<TestEchoSupplier> shared = () -> {
            if (supplier.get() == null) {
                try {
                    supplier.set(new TestEchoSupplier(new ObjectMapper()));
                } catch (java.io.IOException failure) {
                    throw new java.io.UncheckedIOException(failure);
                }
            }
            return supplier.get();
        };
        PlatformConfiguredOwnerFlowIT.GovernedEchoFixture seed;
        com.pip.studio.module.publish.model.vo.PublishArticlePackagePreviewVO originalPreview;
        try {
            try (var v1 = start(shared, false)) {
                var fixture = new PlatformConfiguredOwnerFlowIT();
                v1.getAutowireCapableBeanFactory().autowireBean(fixture);
                seed = fixture.governedEchoFixture(true);
                assertThat(v1.getBean(PublishAdapterRegistry.class).descriptor(seed.version().adapterKey()).version()).isEqualTo(1);
                originalPreview = v1.getBean(PublishPackagePreparationService.class).previewArticle(seed.context(),
                        seed.prepared().confirmation().targets().getFirst().targetId(), Long.valueOf(seed.version().packageVersionId()));
            }
            int calls = supplier.get().records().size();
            int effects = supplier.get().committedEffects();
            try (var v2 = start(shared, true)) {
                var context = seed.context();
                var plans = v2.getBean(PublishPlanService.class);
                var packages = v2.getBean(PublishPackagePreparationService.class);
                var confirmations = v2.getBean(PublishPlanConfirmationService.class);
                var target = plans.detail(context, seed.prepared().planId()).targets().getFirst();
                Long originalId = Long.valueOf(seed.version().packageVersionId());
                assertThat(v2.getBean(PublishAdapterRegistry.class).descriptor(seed.version().adapterKey()).version()).isEqualTo(2);
                var scene = v2.getBean(com.pip.studio.module.account.service.SocialPlatformCatalogService.class).scene(target.sceneKey());
                assertThat(v2.getBean(PublishPackageProjectorRegistry.class).available(seed.version().adapterKey(), scene)).isTrue();
                assertThat(v2.getBean(PublishDeliveryExecutorRegistry.class).available(seed.version().adapterKey(), scene)).isTrue();
                assertThat(v2.getBean("testEchoExecutor", com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutor.class)
                        .adapterVersion()).isEqualTo(2);
                assertThat(packages.previewArticle(context, target.targetId(), originalId)).isEqualTo(originalPreview);
                assertThatThrownBy(() -> confirmations.confirm(context, seed.prepared().confirmation())).isInstanceOf(BusinessException.class);
                var upgraded = packages.reprepare(context, new PublishPackageVersionReprepareForm(context.getWorkspaceId(),
                        target.targetId(), target.version(), originalId, "{\"fields\":{\"author\":\"editor\"}}"));
                assertThat(upgraded.publishPackageId()).isEqualTo(seed.version().publishPackageId());
                assertThat(upgraded.versionNo()).isEqualTo(seed.version().versionNo() + 1);
                assertThat(upgraded.payloadHash()).isEqualTo(seed.version().payloadHash());
                assertThat(upgraded.executionContractHash()).isNotEqualTo(seed.version().executionContractHash());
                assertThat(packages.currentVersion(context, target.targetId()).packageVersionId()).isEqualTo(upgraded.packageVersionId());
                assertThat(packages.previewArticle(context, target.targetId(), originalId)).isEqualTo(originalPreview);
                var upgradedPreview = packages.previewArticle(context, target.targetId(), Long.valueOf(upgraded.packageVersionId()));
                assertThat(upgradedPreview.images()).isEqualTo(originalPreview.images());
                assertThat(v2.getBean(ContentRevisionService.class).detail(seed.ownerContext(), seed.frozen().contentBodyId()).bodyHash())
                        .isEqualTo(seed.frozen().bodyHash());
                assertThatThrownBy(() -> confirmations.confirm(context, seed.prepared().confirmation())).isInstanceOf(BusinessException.class);
                assertThat(supplier.get().records()).hasSize(calls);
                assertThat(supplier.get().committedEffects()).isEqualTo(effects);
            }
        } finally {
            if (supplier.get() != null) supplier.get().close();
        }
    }

    private ConfigurableApplicationContext start(java.util.function.Supplier<TestEchoSupplier> supplier, boolean v2) {
        return new SpringApplicationBuilder(PipStudioApplication.class, HandoffPersistenceFaultConfiguration.class)
                .profiles(v2 ? new String[]{"test", "ownerflow", "echo_upgrade_v2"} : new String[]{"test", "ownerflow"})
                .initializers(new OwnerFlowEnvironment(supplier)).web(WebApplicationType.NONE).run();
    }
}
