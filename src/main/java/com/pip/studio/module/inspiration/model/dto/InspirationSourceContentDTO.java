package com.pip.studio.module.inspiration.model.dto;

import com.pip.studio.common.enums.CreativeSourceScopeEnum;

/**
 * 灵感 Owner 当前实际可读的有界文字，不触发原文抓取或媒体下载。
 *
 * @param reference 已核实权限的来源身份，类型不限制输出形式
 * @param sourceUrl 来源归因地址，不是已核实的出网许可
 * @param scope 正文、摘要、标题或不可读
 * @param text 实际读到的文字，HTML 已转纯文本
 * @param truncated 是否因本次读取上限未取得全部已存内容
 * @param bodyUnavailable 已存正文对象是否读取失败；仍可提供当前可见的摘要/标题
 */
public record InspirationSourceContentDTO(InspirationCreationRefDTO reference, String sourceUrl,
        CreativeSourceScopeEnum scope, String text, boolean truncated, boolean bodyUnavailable) {
    @Override
    public String toString() {
        return "InspirationSourceContentDTO[scope=" + scope + "]";
    }
}
