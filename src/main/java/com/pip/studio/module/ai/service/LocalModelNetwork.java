package com.pip.studio.module.ai.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.ai.client.ModelNetworkScope;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import io.agentscope.core.model.transport.ProxyConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.function.Supplier;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/** 仅独立运行的回环服务读取本机偏好，代理地址不写入中心数据库。 */
@Service
public class LocalModelNetwork {
    private final boolean available;
    public LocalModelNetwork(@Value("${pip-studio.local-model-proxy:false}") boolean enabled,
                             @Value("${server.address:}") String address) {
        available = enabled && Set.of("127.0.0.1","::1").contains(address);
    }
    public record Settings(boolean available, boolean enabled, String host, int port) {}

    private Preferences preferences(WorkspaceRequestContext context) {
        if (context.getWorkspaceId() == null || context.getOperatorUserId() == null)
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        return Preferences.userRoot().node("/pip-studio/model-proxy/" + context.getWorkspaceId()
                + "/" + context.getOperatorUserId());
    }

    public Settings read(WorkspaceRequestContext context) {
        if (!available) return new Settings(false,false,"",0);
        String value = preferences(context).get("http","");
        if (value.isEmpty()) return new Settings(true,false,"127.0.0.1",0);
        String[] parts = value.split(":", -1);
        try {
            if (parts.length == 3) return settings(Boolean.parseBoolean(parts[0]), parts[1], Integer.parseInt(parts[2]));
        } catch (NumberFormatException ignored) { }
        throw new BusinessException(Code.SYSTEM_CONFIG_INVALID);
    }

    static Settings settings(boolean enabled, String host, int port) {
        if (host == null || !host.matches("(?:0|[1-9][0-9]{0,2})(?:[.](?:0|[1-9][0-9]{0,2})){3}")
                || java.util.Arrays.stream(host.split("[.]")).anyMatch(s -> Integer.parseInt(s) > 255)
                || host.startsWith("0.") || Integer.parseInt(host.split("[.]")[0]) >= 224
                || port < 1 || port > 65535)
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "请填写有效的代理 IPv4 地址和 1–65535 之间的端口");
        return new Settings(true,enabled,host,port);
    }

    public Settings save(WorkspaceRequestContext context, boolean enabled, String host, int port) {
        if (!available) throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        var next = settings(enabled,host,port);
        var prefs = preferences(context);
        prefs.put("http", enabled + ":" + host + ":" + port);
        try { prefs.flush(); }
        catch (BackingStoreException ex) { throw new BusinessException(Code.SYSTEM_CONFIG_INVALID); }
        return next;
    }

    public <T> T call(WorkspaceRequestContext context, Supplier<T> operation) {
        var route = read(context);
        return ModelNetworkScope.call(route.enabled() ? ProxyConfig.http(route.host(),route.port()) : null, operation);
    }
}
