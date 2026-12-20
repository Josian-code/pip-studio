package com.pip.studio.module.publish.model.dto;

import java.time.LocalDate;

/** 跟随发布计划结果的最新平台回执，按北京时间收件日归档。 */
public record PublishReceiptDayDTO(LocalDate receivedOn, String status, int targets) {}
