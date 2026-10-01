package com.pip.studio.module.material.service;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * 可选本地音视频转写适配器。
 *
 * <p>外部命令约定为“第一个参数是服务端临时文件路径，标准输出是 UTF-8 纯文本”。
 * 没有显式配置时始终返回 unavailable，不把媒体标题或文件名当成转写结果。</p>
 */
@Component
public class CommandLineMediaTranscriptService implements MaterialMediaTranscriptService {

    private static final Duration TIMEOUT = Duration.ofMinutes(2);
    private static final int MAX_OUTPUT_BYTES = 1_000_000;

    @Override
    public TranscriptResult transcribe(Path mediaFile, String contentType) {
        String command = configured("pip.material.transcript.command",
                "PIP_MATERIAL_TRANSCRIPT_COMMAND");
        if (command.isBlank()) {
            return TranscriptResult.unavailable("未配置受控音视频转写提供方。");
        }
        Process process = null;
        try {
            process = new ProcessBuilder(command, mediaFile.toAbsolutePath().toString())
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            byte[] output = process.getInputStream().readNBytes(MAX_OUTPUT_BYTES + 1);
            boolean finished = process.waitFor(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                return TranscriptResult.unavailable("音视频转写超时，未生成可用文字。");
            }
            if (process.exitValue() != 0 || output.length > MAX_OUTPUT_BYTES) {
                return TranscriptResult.unavailable("音视频转写提供方未返回可用文字。");
            }
            String text = new String(output, StandardCharsets.UTF_8).strip();
            return text.isBlank()
                    ? TranscriptResult.unavailable("音视频转写未返回文字。")
                    : new TranscriptResult(true, text, "configured-command", "");
        } catch (IOException exception) {
            return TranscriptResult.unavailable("音视频转写提供方不可用。");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return TranscriptResult.unavailable("音视频转写被中断，未生成可用文字。");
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
