package com.pip.studio.module.publish.service.adapter;

import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;

/**
 * 冻结发布包的实际投递执行边界。实现必须只依赖请求中的冻结引用，不读取可变正文。
 */
public interface PublishDeliveryExecutor {
    /** 返回该执行器绑定的适配器键。 */
    String adapterKey();

    /** 实际执行代码的协议版本；发布 Worker 将它写入 Attempt，不由管理 API 代填。 */
    int adapterVersion();

    /** 当前代码明确实现的场景组合；未实现者默认拒绝配置激活与最终确认。 */
    default boolean supportsScene(PlatformSceneRefDTO scene) {
        return false;
    }

    /** 判断当前动作是否由该执行器实现。 */
    boolean supports(PublishDeliveryRequestDTO request);

    /**
     * 执行平台协议。外部副作用不得放在数据库事务中。
     *
     * @param request 已通过 Attempt Owner 校验的冻结请求
     * @return 平台无关的执行结果
     */
    default PublishDeliveryResultDTO execute(PublishDeliveryRequestDTO request) throws Exception {
        return execute(request, () -> {
        }, () -> {
        });
    }

    /**
     * 带外部副作用前检查的生产执行入口。实现必须在每次外部调用前调用对应检查器。
     *
     * @param request 已通过 Attempt Owner 校验的冻结请求
     * @param beforeExternalCall 无发布效果的外部调用前检查器
     * @param beforeExternalEffect 上传或提交等发布副作用前检查器
     * @return 平台无关的执行结果
     * @throws Exception 执行或检查失败时抛出
     */
    PublishDeliveryResultDTO execute(PublishDeliveryRequestDTO request, Runnable beforeExternalCall,
            Runnable beforeExternalEffect) throws Exception;
}
