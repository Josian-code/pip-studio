package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文章生成提交表单。
 */
@Data
@Schema(name = "ArticleGenerationForm", description = "文章生成提交表单")
public class ArticleGenerationForm {

    private String sourceType;
    private String customTitle;
    private String hotspotId;
    private String hotspotTitle;
    private String hotspotSource;
    private String hotspotUrl;
    private String hotspotSummary;
    private String hotspotPublishedAt;
    private String hotspotTags;
    private String hotspotItemId;
    private String hotspotTopicId;
    private String expansionId;
    private String expansionItemId;
    private String contentForm;
    private String coreViewpoint;
    private String outline;
    private String referenceLinks;
    private String riskTips;
    private String targetAccountId;
    private String targetPlatformKey;
    private String sourceUrl;
    private String sourceExcerptManual;
    private String keywords;
    private String themeName;
    private String templateScope;
    private String templateKind;
    private String templateKey;
    private String templateLabel;
    private String contentFormat;
    private String wordCountRange;
    private String runQualityCheck;
    private String followEnabled;
    private String riskMode;
    private String followText;
    private String riskText;
    private Long commandId;
    private MultipartFile file;
}
