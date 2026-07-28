package com.pip.studio.module.agent.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.agent.model.form.AssistantHistoryForm;
import com.pip.studio.module.agent.model.form.AssistantStreamForm;
import com.pip.studio.module.agent.model.vo.AssistantClearVO;
import com.pip.studio.module.agent.model.vo.AssistantHistoryVO;
import com.pip.studio.module.agent.service.AssistantService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * 助手问答接口，负责首页智能问答历史、清理和 NDJSON 事件流。
 */
@Tag(name = "助手问答", description = "首页智能问答接口")
@RestController
@RequestMapping("/agent")
@RequiredArgsConstructor
public class AssistantController {

    private final UserService userService;
    private final AssistantService assistantService;

    /**
     * 查询助手历史。
     *
     * @param form    查询参数
     * @param session 当前 HTTP 会话
     * @return 助手历史响应
     */
    @Operation(summary = "查询助手历史")
    @GetMapping("/assistant/history")
    public BaseResult<AssistantHistoryVO> history(@ModelAttribute AssistantHistoryForm form, HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        Integer limit = form == null ? null : form.getLimit();
        AssistantHistoryVO payload = assistantService.historyPayload(user.userId(), limit);
        return BaseResultFactory.creatSuccessResult(payload);
    }

    /**
     * 清空助手历史。
     *
     * @param session 当前 HTTP 会话
     * @return 清空响应
     */
    @Operation(summary = "清空助手历史")
    @PostMapping("/assistant/clear")
    public BaseResult<AssistantClearVO> clear(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        AssistantClearVO payload = assistantService.clearPayload(user.userId());
        return BaseResultFactory.creatSuccessResult(payload);
    }

    /**
     * 输出助手事件流。
     *
     * @param form    请求负载
     * @param session 当前 HTTP 会话
     * @return NDJSON 事件流或错误响应
     */
    @Operation(summary = "输出助手事件流")
    @PostMapping(value = "/assistant/stream", consumes = "application/json", produces = "application/x-ndjson")
    public StreamingResponseBody stream(@RequestBody(required = false) AssistantStreamForm form, HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        AssistantStreamForm safeForm = form == null ? new AssistantStreamForm() : form;
        return outputStream -> assistantService.writeAssistantEvents(user.userId(), safeForm.toExecutionPayload(), outputStream);
    }
}
