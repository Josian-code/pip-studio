package com.pip.studio.module.material.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 按文件字节识别资料类型。文件名和客户端 MIME 只参与候选判断，不能覆盖魔数检查结果。
 */
public final class MaterialSourceFileDetector {

    private static final int HEADER_BYTES = 32 * 1024;
    private static final Set<String> TEXT_SUFFIXES = Set.of("txt", "md", "markdown", "csv", "srt", "vtt");

    private MaterialSourceFileDetector() {
    }

    /**
     * 识别已经下载到受控临时目录的文件。
     *
     * @param file 文件
     * @param fileName 原始文件名
     * @param declaredType 客户端或对象存储声明 MIME
     * @return 服务端检测结果
     */
    public static Detection detect(Path file, String fileName, String declaredType) {
        try {
            byte[] header;
            try (InputStream input = Files.newInputStream(file)) {
                header = input.readNBytes(HEADER_BYTES);
            }
            String suffix = suffix(fileName);
            if (startsWith(header, "%PDF-".getBytes(StandardCharsets.US_ASCII))) {
                return new Detection("application/pdf", "pdf");
            }
            if (isPng(header)) {
                return new Detection("image/png", "image");
            }
            if (isJpeg(header)) {
                return new Detection("image/jpeg", "image");
            }
            if (isGif(header)) {
                return new Detection("image/gif", "image");
            }
            if (isWave(header)) {
                return new Detection("audio/wav", "audio");
            }
            if (isAvi(header)) {
                return new Detection("video/x-msvideo", "video");
            }
            if (isOgg(header)) {
                return new Detection(looksLikeVideoSuffix(suffix) ? "video/ogg" : "audio/ogg",
                        looksLikeVideoSuffix(suffix) ? "video" : "audio");
            }
            if (isWebm(header)) {
                return new Detection("video/webm", "video");
            }
            if (isIsoBmff(header)) {
                return new Detection(looksLikeAudioSuffix(suffix) ? "audio/mp4" : "video/mp4",
                        looksLikeAudioSuffix(suffix) ? "audio" : "video");
            }
            if (isMp3(header, suffix)) {
                return new Detection("audio/mpeg", "audio");
            }
            if (isAdts(header)) {
                return new Detection("audio/aac", "audio");
            }
            if (isZip(header)) {
                return detectOfficeZip(file);
            }
            if (TEXT_SUFFIXES.contains(suffix)) {
                return new Detection(textMime(suffix), "text");
            }
            return new Detection("application/octet-stream", "unknown");
        } catch (IOException exception) {
            throw new BusinessException(Code.OBJECT_STORAGE_READ_FAILED, exception);
        }
    }

    private static Detection detectOfficeZip(Path file) throws IOException {
        boolean word = false;
        boolean sheet = false;
        boolean presentation = false;
        int entries = 0;
        long declaredUncompressedBytes = 0L;
        try (ZipFile zip = new ZipFile(file.toFile())) {
            var contentTypes = zip.getEntry("[Content_Types].xml");
            if (contentTypes != null) {
                String value;
                try (InputStream input = zip.getInputStream(contentTypes)) {
                    value = new String(input.readNBytes(128 * 1024), StandardCharsets.UTF_8);
                }
                word = value.contains("wordprocessingml.document");
                sheet = value.contains("spreadsheetml.sheet");
                presentation = value.contains("presentationml.presentation");
            }
            var entriesIterator = zip.entries();
            while (entriesIterator.hasMoreElements()) {
                ZipEntry entry = entriesIterator.nextElement();
                entries++;
                if (entries > 5000) {
                    throw new BusinessException(Code.CREATIVE_SOURCE_LIMIT_EXCEEDED, "Office 文件目录过大");
                }
                if (!entry.isDirectory() && entry.getSize() > 0) {
                    declaredUncompressedBytes = Math.addExact(declaredUncompressedBytes, entry.getSize());
                    if (declaredUncompressedBytes > 200L * 1024 * 1024) {
                        throw new BusinessException(Code.CREATIVE_SOURCE_LIMIT_EXCEEDED, "Office 文件解压后体量过大");
                    }
                }
            }
        }
        if (word) {
            return new Detection("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "office");
        }
        if (sheet) {
            return new Detection("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "office");
        }
        if (presentation) {
            return new Detection("application/vnd.openxmlformats-officedocument.presentationml.presentation", "office");
        }
        return new Detection("application/zip", "archive");
    }

    private static boolean isZip(byte[] bytes) {
        return bytes.length >= 4 && bytes[0] == 'P' && bytes[1] == 'K'
                && ((bytes[2] == 3 && bytes[3] == 4) || (bytes[2] == 5 && bytes[3] == 6)
                || (bytes[2] == 7 && bytes[3] == 8));
    }

    private static boolean isPng(byte[] bytes) {
        return startsWith(bytes, new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
    }

    private static boolean isJpeg(byte[] bytes) {
        return bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF;
    }

    private static boolean isGif(byte[] bytes) {
        return startsWith(bytes, "GIF87a".getBytes(StandardCharsets.US_ASCII))
                || startsWith(bytes, "GIF89a".getBytes(StandardCharsets.US_ASCII));
    }

    private static boolean isWave(byte[] bytes) {
        return bytes.length >= 12 && ascii(bytes, 0, 4).equals("RIFF")
                && ascii(bytes, 8, 4).equals("WAVE");
    }

    private static boolean isAvi(byte[] bytes) {
        return bytes.length >= 12 && ascii(bytes, 0, 4).equals("RIFF")
                && ascii(bytes, 8, 4).equals("AVI ");
    }

    private static boolean isOgg(byte[] bytes) {
        return startsWith(bytes, "OggS".getBytes(StandardCharsets.US_ASCII));
    }

    private static boolean isWebm(byte[] bytes) {
        return bytes.length >= 4 && (bytes[0] & 0xFF) == 0x1A
                && (bytes[1] & 0xFF) == 0x45 && (bytes[2] & 0xFF) == 0xDF
                && (bytes[3] & 0xFF) == 0xA3;
    }

    private static boolean isIsoBmff(byte[] bytes) {
        return bytes.length >= 12 && ascii(bytes, 4, 4).equals("ftyp");
    }

    private static boolean isMp3(byte[] bytes, String suffix) {
        if (startsWith(bytes, "ID3".getBytes(StandardCharsets.US_ASCII))) {
            return true;
        }
        if (bytes.length < 2 || (bytes[0] & 0xFF) != 0xFF) {
            return false;
        }
        return (bytes[1] & 0xE0) == 0xE0;
    }

    private static boolean isAdts(byte[] bytes) {
        return bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xF6) == 0xF0;
    }

    private static boolean looksLikeVideoSuffix(String suffix) {
        return "ogv".equals(suffix);
    }

    private static boolean looksLikeAudioSuffix(String suffix) {
        return Set.of("m4a", "m4b", "aac").contains(suffix);
    }

    private static String textMime(String suffix) {
        return switch (suffix) {
            case "md", "markdown" -> "text/markdown";
            case "csv" -> "text/csv";
            case "srt" -> "application/x-subrip";
            case "vtt" -> "text/vtt";
            default -> "text/plain";
        };
    }

    private static boolean startsWith(byte[] value, byte[] prefix) {
        if (value.length < prefix.length) {
            return false;
        }
        for (int index = 0; index < prefix.length; index++) {
            if (value[index] != prefix[index]) {
                return false;
            }
        }
        return true;
    }

    private static String ascii(byte[] bytes, int offset, int length) {
        if (offset < 0 || offset + length > bytes.length) {
            return "";
        }
        return new String(bytes, offset, length, StandardCharsets.US_ASCII);
    }

    private static String suffix(String fileName) {
        String value = fileName == null ? "" : fileName.trim().toLowerCase(Locale.ROOT);
        int dot = value.lastIndexOf('.');
        return dot < 0 ? "" : value.substring(dot + 1);
    }

    /**
     * 服务端文件检测结果。
     *
     * @param contentType 实际 MIME 候选
     * @param family document、image、audio、video、text 或 unknown
     */
    public record Detection(String contentType, String family) {
    }
}
