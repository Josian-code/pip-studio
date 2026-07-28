package com.pip.studio.module.material.model.dto;

import java.util.List;

/**
 * 文章内容规划中供媒体模块消费的最小快照。
 *
 * @param sections     规划小节
 * @param inlineImages 正文配图规划
 */
public record ArticleContentPlanSnapshot(
        List<Section> sections,
        List<InlineImage> inlineImages
) {

    public ArticleContentPlanSnapshot {
        sections = sections == null ? List.of() : List.copyOf(sections);
        inlineImages = inlineImages == null ? List.of() : List.copyOf(inlineImages);
    }

    public static ArticleContentPlanSnapshot empty() {
        return new ArticleContentPlanSnapshot(List.of(), List.of());
    }

    public int sectionCount() {
        return sections.size();
    }

    /**
     * 内容规划小节快照。
     *
     * @param planSectionId   规划小节 ID
     * @param planSectionIndex 规划小节序号
     * @param heading         小节标题
     * @param title           小节标题别名
     * @param evidenceAnchor  小节支撑锚点
     * @param goal            小节目标
     */
    public record Section(
            String planSectionId,
            int planSectionIndex,
            String heading,
            String title,
            String evidenceAnchor,
            String goal
    ) {

        public Section {
            planSectionId = stringValue(planSectionId);
            heading = stringValue(heading);
            title = stringValue(title);
            evidenceAnchor = stringValue(evidenceAnchor);
            goal = stringValue(goal);
        }
    }

    /**
     * 正文配图规划快照。
     *
     * @param imageId                   配图 ID
     * @param prompt                    生图提示
     * @param insertAfterSectionIndex   插入小节序号
     * @param insertAfterParagraphIndex 插入段落序号
     * @param planSectionId             规划小节 ID
     * @param caption                   图注
     * @param alt                       图片 alt
     * @param sectionHeading            小节标题
     * @param sectionAnchor             小节内容锚点
     */
    public record InlineImage(
            String imageId,
            String prompt,
            int insertAfterSectionIndex,
            int insertAfterParagraphIndex,
            String planSectionId,
            String caption,
            String alt,
            String sectionHeading,
            String sectionAnchor
    ) {

        public InlineImage {
            imageId = stringValue(imageId);
            prompt = stringValue(prompt);
            planSectionId = stringValue(planSectionId);
            caption = stringValue(caption);
            alt = stringValue(alt);
            sectionHeading = stringValue(sectionHeading);
            sectionAnchor = stringValue(sectionAnchor);
        }
    }

    private static String stringValue(String value) {
        return value == null ? "" : value;
    }
}
