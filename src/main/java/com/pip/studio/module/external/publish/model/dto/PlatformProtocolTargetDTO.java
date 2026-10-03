package com.pip.studio.module.external.publish.model.dto;

import java.net.URI;
import java.util.List;

/** 经核验的单次协议目标，仅交 external 协议实现；不存入 Command/Job 或返回 HTTP。 */
public record PlatformProtocolTargetDTO(PlatformProtocolEndpointDescriptorDTO descriptor, URI baseUri,
        List<String> allowedPathPrefixes) {
    public PlatformProtocolTargetDTO { allowedPathPrefixes = List.copyOf(allowedPathPrefixes); }
    @Override
    public String toString() { return "PlatformProtocolTarget[redacted]"; }
}
