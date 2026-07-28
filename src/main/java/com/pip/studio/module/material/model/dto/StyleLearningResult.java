package com.pip.studio.module.material.model.dto;

/**
 * 风格学习结果。
 *
 * @param themeKey     主题键
 * @param status       学习状态
 * @param notes        学习备注
 * @param themeCss     主题 CSS
 * @param snapshotHtml 快照 HTML
 */
public record StyleLearningResult(String themeKey, String status, String notes, String themeCss, String snapshotHtml) {

    public StyleLearningResult(String themeKey, String status, String notes) {
        this(themeKey, status, notes, "", "");
    }
}
