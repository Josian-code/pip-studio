package com.pip.studio.common.util;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Classpath 文本资源读取工具，只负责纯技术读取，不承载业务资源归属。
 */
public final class ClassPathTextResources {
    private ClassPathTextResources() {
    }

    /**
     * 读取 classpath 下的 UTF-8 文本资源。
     *
     * @param path classpath 相对路径
     * @return 资源文本
     * @throws IOException 资源不存在或读取失败时抛出
     */
    public static String readUtf8(String path) throws IOException {
        return readUtf8(new ClassPathResource(TextValues.trimToEmpty(path)));
    }

    /**
     * 读取 UTF-8 文本资源。
     *
     * @param resource 资源对象
     * @return 资源文本
     * @throws IOException 资源不存在或读取失败时抛出
     */
    public static String readUtf8(Resource resource) throws IOException {
        if (resource == null || !resource.exists()) {
            throw new IOException("Classpath text resource does not exist.");
        }
        return resource.getContentAsString(StandardCharsets.UTF_8);
    }
}
