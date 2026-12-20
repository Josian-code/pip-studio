package com.pip.studio.module.agent.model.vo;

import java.util.List;

/** 按最近操作倒序的会话、翻页标记和本人空间默认选择。 */
public record AssistantSessionsVO(List<AssistantSessionVO> items, boolean hasMore, AssistantSessionVO preference) {}
