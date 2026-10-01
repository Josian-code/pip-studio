package com.pip.studio.module.material.service;

import com.pip.studio.module.material.model.dto.MaterialSourceParseResult;

import java.nio.file.Path;

/**
 * 可选音视频转写扩展接口。元数据解析与转写分离，未接入提供方时不能伪造字幕。
 */
public interface MaterialMediaTranscriptService {

    /**
     * 尝试从音视频提取文字。
     *
     * @param mediaFile 已完成对象归属校验的临时媒体文件
     * @param contentType 服务端检测到的媒体 MIME
     * @return 仅返回真实提供方生成的文字；未接入时返回空结果
     */
    TranscriptResult transcribe(Path mediaFile, String contentType);

    record TranscriptResult(boolean available, String text, String provider, String message) {
        public TranscriptResult {
            text = text == null ? "" : text;
            provider = provider == null ? "" : provider;
            message = message == null ? "" : message;
        }

        public static TranscriptResult unavailable(String message) {
            return new TranscriptResult(false, "", "", message);
        }
    }
}
