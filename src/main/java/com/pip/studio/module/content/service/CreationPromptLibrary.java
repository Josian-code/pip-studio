package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.service.SystemSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.core.io.ClassPathResource;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 只在编译新任务时解析提示词；历史任务继续使用已冻结的输入。 */
@Service
@RequiredArgsConstructor
public class CreationPromptLibrary {
    private final SystemSettingService settings;
    private final ObjectMapper mapper;
    public enum Template {
        ARTICLE("图文正文"), PLAN("文章规划"), REPLACE("选区改写"), INSERT("光标续写"), REPLICA("爆款复刻分析"),
        DIAGNOSIS("改写前诊断"),
        MD_BATCH("Markdown 批量修订"),
        MD_BLOCK("Markdown 单段修订"),
        HTML_BATCH("富文本批量修订"),
        HTML_BLOCK("富文本单段修订"),
        ACCEPT("整稿修订验收"),
        ACCEPT_BLOCK("单段修订验收"),
        REWRITE("整稿改写"),
        SLOT_BODY("模板正文填充"),
        LEGACY_BODY("传统图文正文"),
        SLOT_PLAN("模板结构规划"), IMAGE("图片创作"), IMAGE_REFERENCE("参考图创作");
        public final String label;
        Template(String label) { this.label=label; }
        public String original() {
            if (this==PLAN) return ArticleContentPlanService.systemPrompt();
            try { return new ClassPathResource("prompts/creation/"+name()+".txt").getContentAsString(StandardCharsets.UTF_8); }
            catch(java.io.IOException e) { throw new IllegalStateException("创作提示词资源缺失: "+name(), e); }
        }
    }
    public String resolve(Template template) {
        var json=settings.getValueJson("creation.prompt."+template.name());
        if (!json.isBlank()) try { var text=mapper.readTree(json).path("text").asText(); if (!text.isBlank()) return text; }
        catch(java.io.IOException e) { throw new BusinessException(Code.SYSTEM_CONFIG_INVALID); }
        return template.original();
    }
    public void save(Template template, String text) {
        if (text==null || text.length()>64000) throw new BusinessException(Code.SYSTEM_CONFIG_INVALID);
        settings.saveValueJson("creation.prompt."+template.name(),mapper.createObjectNode().put("text",text).toString());
    }
}
