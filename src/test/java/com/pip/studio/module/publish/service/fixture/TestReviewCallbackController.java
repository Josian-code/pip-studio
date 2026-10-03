package com.pip.studio.module.publish.service.fixture;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.publish.model.vo.PublishProviderStatusVO;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 仅测试类路径的投稿审核回调，生产制品不包含此 HTTP 路由。 */
@RestController
@Profile("test & !prod")
@RequestMapping("/publish/testReview")
public class TestReviewCallbackController {
    private final TestReviewCallbackService callbacks;

    public TestReviewCallbackController(TestReviewCallbackService callbacks) {
        this.callbacks = callbacks;
    }

    /** 对测试协议签名 body 做 HTTP 适配，实际核验及状态机均在 Service。 */
    @PostMapping("/callback")
    public BaseResult<PublishProviderStatusVO> callback(@RequestBody String body,
            @RequestHeader("X-Test-Review-Signature") String signature) {
        return BaseResultFactory.creatSuccessResult(
                PublishProviderStatusVO.from(callbacks.accept(body, signature)));
    }
}
