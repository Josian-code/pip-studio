package com.pip.studio.module.ai.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.form.ModelCatalogFetchForm;
import com.pip.studio.module.external.ai.client.TextModelConnectionProbeClient;
import com.pip.studio.module.external.ai.model.dto.TextModelConnectionProbeRequestDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 文本发送最小调用，媒体只核对厂商目录，不产生生成任务。 */
@Service
@RequiredArgsConstructor
public class ModelProbeService {
    private final TextModelConnectionProbeClient text;
    private final ModelCatalogFetchService catalog;
    private final SystemDefaultModelService defaults;
    private final MemberModelService members;

    public record Result(String message) {}

    public Result platform(String type, SystemDefaultModelService.Form form) {
        return probe(defaults.forTest(type,form));
    }

    public Result personal(WorkspaceRequestContext context, MemberModelService.Change change) {
        return probe(members.mediaForTest(context,change));
    }

    private Result probe(SystemDefaultModelService.Resolved model) {
        var binding = model.binding();
        if ("llm".equals(binding.type())) {
            var result = text.probe(new TextModelConnectionProbeRequestDTO(model.format(),binding.baseUrl(),
                    model.model(),binding.apiKey(),30));
            if (!result.ok()) throw new BusinessException(Code.TEXT_MODEL_REQUEST_FAILED,
                    result.httpStatus() == 0 ? "无法连接模型服务" : "模型测试失败，HTTP " + result.httpStatus());
            return new Result("文本模型已响应");
        }
        var form = new ModelCatalogFetchForm();
        form.setApiFormat(model.format());
        form.setApiKey(binding.apiKey());
        form.setBaseUrl(binding.baseUrl());
        try {
            if (catalog.fetchModels(form).stream().anyMatch(row -> model.model().equals(row.getId())))
                return new Result("目录可访问，已找到该模型，未执行生成");
        } catch (BusinessException exception) {
            throw new BusinessException(Code.TEXT_MODEL_REQUEST_FAILED, "未能读取模型目录，请检查地址、密钥和厂商是否支持目录查询");
        }
        throw new BusinessException(Code.TEXT_MODEL_REQUEST_FAILED, "已连接，但厂商目录中未找到该模型");
    }
}
