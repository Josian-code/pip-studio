package com.pip.studio.module.publish.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 发布适配器运行实例配置。
 *
 * <p>实例标识和部署版本必须由部署环境注入，不能依赖进程启动时随机生成，
 * 否则后台无法识别多实例、混合版本和旧实例残留。</p>
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "pip-studio.publish")
public class PublishAdapterRuntimeProperties {
    /** 当前发布执行实例的稳定标识；同一实例重启后仍应保持不变。 */
    private String instanceId = "publish-worker-local";

    /** 当前发布适配器部署版本，用于识别灰度、混合版本和回滚残留。 */
    private String adapterDeployVersion = "local";
}
