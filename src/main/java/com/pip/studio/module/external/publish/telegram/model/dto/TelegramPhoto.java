package com.pip.studio.module.external.publish.telegram.model.dto;

import java.nio.file.Path;

/** 仅限本次上传的服务器临时文件，文件名与用户提供的 URL 均不发送。 */
public record TelegramPhoto(Path path, String contentType) {}
