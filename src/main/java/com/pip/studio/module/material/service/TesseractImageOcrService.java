package com.pip.studio.module.material.service;

import com.pip.studio.module.material.model.dto.MaterialImageOcrResult;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * 可选 Tesseract OCR 适配器。
 *
 * <p>默认关闭：只有显式设置 {@code pip.material.ocr.tesseract.command}
 * 或 {@code PIP_MATERIAL_OCR_TESSERACT_COMMAND} 才会启动外部程序。参数通过
 * {@link ProcessBuilder} 分项传递，不经过 shell，不允许用户控制命令。</p>
 */
@Component
public class TesseractImageOcrService implements MaterialImageOcrService {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final int MAX_OUTPUT_BYTES = 200_000;

    @Override
    public MaterialImageOcrResult extract(Path imageFile, String contentType) {
        String command = configured("pip.material.ocr.tesseract.command",
                "PIP_MATERIAL_OCR_TESSERACT_COMMAND");
        if (command.isBlank()) {
            return MaterialImageOcrResult.unavailable("未配置受控 Tesseract OCR 提供方。");
        }
        String language = configured("pip.material.ocr.tesseract.language",
                "PIP_MATERIAL_OCR_TESSERACT_LANGUAGE");
        if (language.isBlank()) {
            language = "eng";
        }
        Process process = null;
        try {
            process = new ProcessBuilder(command, imageFile.toAbsolutePath().toString(),
                    "stdout", "-l", language)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            byte[] output = process.getInputStream().readNBytes(MAX_OUTPUT_BYTES + 1);
            boolean finished = process.waitFor(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                return MaterialImageOcrResult.unavailable("OCR 超时，未生成可用文字。");
            }
            if (process.exitValue() != 0 || output.length > MAX_OUTPUT_BYTES) {
                return MaterialImageOcrResult.unavailable("OCR 提供方未返回可用文字。");
            }
            String text = new String(output, StandardCharsets.UTF_8).strip();
            return text.isBlank()
                    ? MaterialImageOcrResult.unavailable("OCR 未识别到文字。")
                    : new MaterialImageOcrResult(true, text, "tesseract", "");
        } catch (IOException exception) {
            return MaterialImageOcrResult.unavailable("OCR 提供方不可用。");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return MaterialImageOcrResult.unavailable("OCR 被中断，未生成可用文字。");
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    private String configured(String property, String environment) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) {
            value = System.getenv(environment);
        }
        return value == null ? "" : value.trim();
    }
}
