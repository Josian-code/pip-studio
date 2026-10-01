package com.pip.studio.module.publish.model.dto;

import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSnapshotDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 发布 Owner 保存的原执行版本；不接收客户端快照，不包含秘密或实际地址。 */
public record PublishProtocolExecutionSnapshotDTO(
        @Schema(description = "冻结快照版本，当前为 1") int schemaVersion,
        @Schema(description = "原受控协议目标") PlatformProtocolBindingSnapshotDTO bindingSnapshot,
        @Schema(description = "账号身份业务版本") int identityVersion,
        @Schema(description = "授权业务版本") int authVersion,
        @Schema(description = "原凭据 CAS 版本") Long credentialVersion,
        @Schema(description = "实际适配器键") String adapterKey,
        @Schema(description = "实际解析的适配器契约版本") int adapterVersion) {}
