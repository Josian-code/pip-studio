package com.pip.studio.module.publish.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 发布适配器实例运行事实；静态 Registry 声明不能替代该状态。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_publish_adapter_runtime_status")
@Schema(name = "TbPublishAdapterRuntimeStatus", description = "发布适配器运行状态")
public class TbPublishAdapterRuntimeStatus extends BaseEntity {
    @TableField("f_instance_id")
    private String instanceId;
    @TableField("f_adapter_key")
    private String adapterKey;
    @TableField("f_deploy_version")
    private String deployVersion;
    @TableField("f_ready")
    private Boolean ready;
    @TableField("f_health_status")
    private String healthStatus;
    @TableField("f_circuit_state")
    private String circuitState;
    @TableField("f_heartbeat_time")
    private LocalDateTime heartbeatTime;
    @TableField("f_failure_rate")
    private BigDecimal failureRate;
    @TableField("f_average_latency_ms")
    private Long averageLatencyMs;
    @TableField("f_capabilities_json")
    private String capabilitiesJson;
}
