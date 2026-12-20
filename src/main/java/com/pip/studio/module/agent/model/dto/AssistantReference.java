package com.pip.studio.module.agent.model.dto;

/**
 * 本轮用户主动添加的文本快照。文本作为用户输入，不允许将客户端提供的标题或正文用作权限凭证。
 * @param kind idea 灵感，work 作品摘要，material 素材摘录，excerpt 选区，answer 已有回复
 * @param id 当前来源的业务标识或摘录键
 * @param label 显示名称
 * @param text 预览过的明文摘录
 */
public record AssistantReference(String kind, String id, String label, String text) {}
