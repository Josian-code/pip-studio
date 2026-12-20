package com.pip.studio.module.content.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.module.content.model.dto.ContentRevisionDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import java.util.List;

/** 只带入原生成版本中与文字编辑相关的条件。手工稿没有原版本，沿用正文自身的表达。 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
record ArticleEditGuidance(String audience, String languageTag, String writingPersona, String tone,
                           String wording, List<String> avoidTerms, List<String> mustPreserve) {
    static ArticleEditGuidance from(WorkspaceRequestContext context, ContentRevisionDTO body,
                                    CreativeBriefVersionService versions) {
        if (body.briefVersionId() == null) return null;
        var rules = versions.detail(context, body.briefVersionId()).preparation().input().requirements().effective();
        return new ArticleEditGuidance(rules.audience(), rules.languageTag(), rules.writingPersona(), rules.tone(),
                CreativeRequirementService.bodyWording(rules.notes()), rules.avoidTerms(), rules.mustPreserve());
    }
}
