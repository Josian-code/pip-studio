package com.pip.studio.module.material.service;

import com.pip.studio.module.material.model.dto.MaterialImageOcrResult;

import java.nio.file.Path;

/**
 * 可选图片 OCR 扩展接口。实现必须是受控本地能力，不得把用户输入拼接到 shell 命令。
 */
public interface MaterialImageOcrService {

    /**
     * 读取图片中的文字。
     *
     * @param imageFile 已完成对象归属校验的临时图片
     * @param contentType 服务端检测到的图片 MIME
     * @return 实际 OCR 结果或明确不可用结果
     */
    MaterialImageOcrResult extract(Path imageFile, String contentType);
}
