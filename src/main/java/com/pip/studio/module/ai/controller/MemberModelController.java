package com.pip.studio.module.ai.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.ai.service.LocalModelNetwork;
import com.pip.studio.module.ai.service.MemberModelService;
import com.pip.studio.module.ai.service.ModelProbeService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/ai/memberModels")
@RequiredArgsConstructor
public class MemberModelController {
    private final WorkspaceContextService contexts;
    private final MemberModelService members;
    private final ModelProbeService probes;
    private final LocalModelNetwork network;

    @GetMapping
    public BaseResult<?> list(@RequestParam Long workspaceId, HttpServletResponse response) {
        response.setHeader("Cache-Control","no-store");
        return BaseResultFactory.creatSuccessResult(members.list(contexts.resolveCurrent(workspaceId,"ai")));
    }

    @PostMapping("/save")
    public BaseResult<?> save(@RequestBody @Valid MemberModelService.Change form) {
        return BaseResultFactory.creatSuccessResult(members.save(contexts.resolveCurrent(form.workspaceId(),"ai"),form));
    }

    @PostMapping("/test")
    public BaseResult<?> test(@RequestBody @Valid MemberModelService.Change form) {
        var context = contexts.resolveCurrent(form.workspaceId(),"ai");
        return BaseResultFactory.creatSuccessResult(network.call(context, () -> probes.personal(context,form)));
    }

    public record ProxyForm(@NotNull @Positive Long workspaceId, boolean enabled, String host, int port) {}

    @GetMapping("/proxy")
    public BaseResult<?> proxy(@RequestParam Long workspaceId, HttpServletResponse response) {
        response.setHeader("Cache-Control","no-store");
        return BaseResultFactory.creatSuccessResult(network.read(contexts.resolveCurrent(workspaceId,"ai")));
    }

    @PostMapping("/proxy")
    public BaseResult<?> proxy(@RequestBody @Valid ProxyForm form) {
        return BaseResultFactory.creatSuccessResult(network.save(contexts.resolveCurrent(form.workspaceId(),"ai"),
                form.enabled(),form.host(),form.port()));
    }
}
