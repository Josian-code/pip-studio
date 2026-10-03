package com.pip.studio.module.publish.service.fixture;

import com.pip.studio.module.external.publish.testreview.client.TestReviewCallbackVerifier;
import com.pip.studio.module.publish.model.dto.PublishProviderStatusDTO;
import com.pip.studio.module.publish.service.PublishProviderStatusService;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/** 测试协议回调编排：external 验签，publish Owner 保存后续审核事实。 */
@Service
@Profile("test & !prod")
public class TestReviewCallbackService {
    private final TestReviewCallbackVerifier verifier;
    private final PublishProviderStatusService statuses;

    public TestReviewCallbackService(TestReviewCallbackVerifier verifier, PublishProviderStatusService statuses) {
        this.verifier = verifier;
        this.statuses = statuses;
    }

    /** 验签后提交已核实的协议事件，不执行平台投递。 */
    public PublishProviderStatusDTO accept(String body, String signature) {
        return statuses.recordVerified(verifier.verify(body, signature));
    }
}
