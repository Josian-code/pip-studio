package com.pip.studio.module.external.hotspot.model.dto;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/**
 * 已校验的上游媒体流；调用方必须关闭，不保存媒体文件。
 * @param status HTTP 状态，支持 200、206 和 416
 * @param headers 播放所需的类型、长度和字节范围响应头
 * @param body 按需读取的媒体输入流
 * @param cacheHit 是否由本实例的短期内存缓存提供
 */
public record MediaStreamDTO(int status, Map<String, String> headers, InputStream body, boolean cacheHit) implements AutoCloseable {
    public MediaStreamDTO(int status, Map<String, String> headers, InputStream body) {
        this(status, headers, body, false);
    }

    @Override
    public void close() throws IOException {
        body.close();
    }
}
