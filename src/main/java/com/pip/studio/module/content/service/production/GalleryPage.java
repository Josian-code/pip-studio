package com.pip.studio.module.content.service.production;

import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO.GalleryPlan;

/** 在已经报价的单图调用内分配本页任务。相邻页只用于避免重复。 */
record GalleryPage(String focus, String copy, String previous, String next) {
    static GalleryPage forIndex(GalleryPlan plan, int index, int total) {
        return new GalleryPage(focus(index, total), copy(plan, index),
                neighbor(plan, index - 1, total), neighbor(plan, index + 1, total));
    }

    private static String neighbor(GalleryPlan plan, int index, int total) {
        if (index < 0 || index >= total) return "";
        String text = copy(plan, index);
        return text.isEmpty() ? focus(index, total) : text;
    }

    private static String copy(GalleryPlan plan, int index) {
        return plan == null || index >= plan.pages().size() ? "" : plan.pages().get(index).strip();
    }

    private static String focus(int index, int total) {
        if (total == 1) return "单张独立成图，用一个视觉主体讲清核心信息和必要条件。";
        if (index == 0) return "首图呈现读者关心的问题或主题场景，给下一张留出解释空间。";
        if (index == total - 1) return "末图给出答案、适用条件或容易遗漏的例外，用具体细节收尾。";
        return "按资料顺序呈现第 %d 个要点，聚焦一个对应细节，不重复首图。".formatted(index);
    }
}
