package com.pip.studio.module.execution.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.agent.service.AssistantDispatchService;
import com.pip.studio.module.execution.model.dto.AssistantDeviceDTO;
import com.pip.studio.module.execution.model.form.AssistantDeviceForm;
import com.pip.studio.module.execution.model.form.AssistantWorkerForm;
import com.pip.studio.module.execution.model.vo.AssistantPairVO;
import com.pip.studio.module.execution.model.vo.AssistantWorkerVO;
import com.pip.studio.module.execution.service.AssistantDeviceService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 浏览器使用原 Session，独立连接器只持有单台设备凭据。 */
@Tag(name = "助手连接器")
@RestController
@RequiredArgsConstructor
@RequestMapping("/execution/device")
public class AssistantDeviceController {
    private final AssistantDeviceService devices;
    private final WorkspaceContextService contexts;
    private final AssistantDispatchService dispatch;

    @Operation(summary = "生成一次性配对码")
    @PostMapping("/pair")
    public BaseResult<AssistantPairVO> pair(@RequestBody AssistantDeviceForm form) {
        return BaseResultFactory.creatSuccessResult(devices.pair(contexts.resolveCurrent(form.workspaceId(), "assistant")));
    }

    @Operation(summary = "核对设备、重新检测或解除连接")
    @PostMapping("/{action:confirm|refresh|revoke}")
    public BaseResult<AssistantDeviceDTO> update(@PathVariable String action, @RequestBody AssistantDeviceForm form) {
        var ctx = contexts.resolveCurrent(form.workspaceId(), "assistant");
        return BaseResultFactory.creatSuccessResult(dispatch.updateDevice(ctx, form.deviceId(), action, form.verification()));
    }

    @Operation(summary = "连接器主动配对、心跳、领取、检查和回执")
    @PostMapping(value = "/client", consumes = "application/json")
    public BaseResult<AssistantWorkerVO> client(@RequestHeader("X-Pip-Device") String credential,
            @RequestBody AssistantWorkerForm form) {
        return BaseResultFactory.creatSuccessResult(dispatch.client(credential, form));
    }
}
