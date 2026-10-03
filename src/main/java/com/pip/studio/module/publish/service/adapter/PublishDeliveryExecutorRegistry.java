package com.pip.studio.module.publish.service.adapter;

import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * 发布执行器索引。未知适配器返回空，不允许回退到其他平台或旧链路。
 */
@Service
public class PublishDeliveryExecutorRegistry {
    private final List<PublishDeliveryExecutor> executors;

    public PublishDeliveryExecutorRegistry(List<PublishDeliveryExecutor> executors) {
        this.executors = executors == null ? List.of() : List.copyOf(executors);
    }

    /** 当前实例仅对唯一且精确匹配的场景报告执行链路，不能由适配器元数据代替。 */
    public boolean available(String adapterKey, PlatformSceneRefDTO scene) {
        if (adapterKey == null || scene == null) return false;
        return executors.stream().filter(executor -> Objects.equals(executor.adapterKey(), adapterKey)
                && executor.supportsScene(scene)).limit(2).count() == 1;
    }

    /** 当前执行实例是否加载了指定适配器的至少一个执行器。 */
    public boolean hasAdapter(String adapterKey) {
        return adapterKey != null
                && executors.stream().anyMatch(executor -> Objects.equals(executor.adapterKey(), adapterKey));
    }

    /** 按冻结包适配器键和动作查找唯一执行器。 */
    public PublishDeliveryExecutor find(String adapterKey, com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO request) {
        if (adapterKey == null || request == null) return null;
        var matches = executors.stream()
                .filter(executor -> java.util.Objects.equals(executor.adapterKey(), adapterKey))
                .filter(executor -> executor.supports(request))
                .limit(2).toList();
        return matches.size() == 1 ? matches.getFirst() : null;
    }
}
