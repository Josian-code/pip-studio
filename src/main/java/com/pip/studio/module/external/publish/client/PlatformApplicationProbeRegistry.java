package com.pip.studio.module.external.publish.client;

import com.pip.studio.module.external.publish.model.dto.PlatformApplicationProbeRequestDTO;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * 已部署平台应用探测器索引；同一平台和授权方式不能存在多个不确定实现。
 */
@Service
public class PlatformApplicationProbeRegistry {
    private final List<PlatformApplicationProbe> probes;

    public PlatformApplicationProbeRegistry(List<PlatformApplicationProbe> definitions) {
        this.probes = (definitions == null ? List.<PlatformApplicationProbe>of() : definitions).stream()
                .filter(Objects::nonNull)
                .toList();
        long duplicateKeys = probes.stream().map(PlatformApplicationProbe::probeKey).filter(Objects::nonNull)
                .distinct().count();
        if (duplicateKeys != probes.size()) {
            throw new IllegalStateException("平台应用探测器标识缺失或重复");
        }
    }

    /** 查找唯一匹配的探测器；无匹配时返回空，多个匹配由部署错误显式失败。 */
    public PlatformApplicationProbe find(PlatformApplicationProbeRequestDTO request) {
        if (request == null) {
            return null;
        }
        List<PlatformApplicationProbe> matches = matching(request.platformKey(), request.authType());
        if (matches.size() > 1) {
            throw new IllegalStateException("平台应用探测器匹配不唯一");
        }
        return matches.isEmpty() ? null : matches.getFirst();
    }

    /** 判断指定平台和授权方式是否恰好有一个已部署探测器。 */
    public boolean supports(String platformKey, String authType) {
        return matching(platformKey, authType).size() == 1;
    }

    private List<PlatformApplicationProbe> matching(String platformKey, String authType) {
        return probes.stream()
                .filter(value -> value.supports(platformKey, authType))
                .limit(2)
                .toList();
    }
}
