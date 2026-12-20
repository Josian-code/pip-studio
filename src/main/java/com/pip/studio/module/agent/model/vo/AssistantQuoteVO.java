package com.pip.studio.module.agent.model.vo;

/** 聊天确认只返回本轮可见的模型、用途、调用上限和资料范围，不返回密钥或端点。 */
public record AssistantQuoteVO(String hash, String configuration, String source, String model, String planner,
        String maximumUnits, int maximumCalls, String notice, String context) {}
