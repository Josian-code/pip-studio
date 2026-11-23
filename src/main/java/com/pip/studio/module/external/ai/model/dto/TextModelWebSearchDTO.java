package com.pip.studio.module.external.ai.model.dto;

import java.util.List;

/** 供应商实际返回的检索状态和引用地址；不从模型正文猜测搜索是否发生。 */
public record TextModelWebSearchDTO(boolean completed, List<Source> sources) {
    public TextModelWebSearchDTO { sources = List.copyOf(sources); }
    public record Source(String title, String url) { }
}
