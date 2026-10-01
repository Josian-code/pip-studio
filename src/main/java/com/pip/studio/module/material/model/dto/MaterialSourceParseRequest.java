package com.pip.studio.module.material.model.dto;

import java.nio.file.Path;

/**
 * 已完成 Workspace 对象校验后的资料解析请求。
 *
 * @param file              已下载到受控临时目录的文件
 * @param fileName          用户原始文件名，仅用于格式识别和展示
 * @param declaredType      存储元数据中的声明 MIME，不作为真实类型依据
 * @param detectedType      服务端按文件字节识别的 MIME
 * @param sizeBytes         已核对的真实字节数
 * @param requestOcr        是否请求可选 OCR
 * @param requestTranscript 是否请求可选音视频转写
 */
public record MaterialSourceParseRequest(
        Path file,
        String fileName,
        String declaredType,
        String detectedType,
        long sizeBytes,
        boolean requestOcr,
        boolean requestTranscript
) {
}
