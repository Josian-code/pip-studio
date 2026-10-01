package com.pip.studio.module.material.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.material.model.dto.MaterialSourceParseResult;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 音视频容器元数据读取器。只读取文件头和必要的容器元数据，不执行媒体内容。
 */
@Service
public class MaterialMediaMetadataService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final int HEADER_LIMIT = 16 * 1024 * 1024;

    /**
     * 读取音视频元数据。
     *
     * @param file 受控临时文件
     * @param contentType 服务端检测到的 MIME
     * @param sizeBytes 真实文件大小
     * @return 元数据解析结果
     */
    public MaterialSourceParseResult probe(Path file, String contentType, long sizeBytes) {
        try {
            byte[] header = probeBytes(file, sizeBytes);
            ObjectNode metadata = OBJECT_MAPPER.createObjectNode();
            metadata.put("contentType", contentType);
            metadata.put("sizeBytes", sizeBytes);
            Long durationMs = null;
            Integer width = null;
            Integer height = null;
            if ("audio/wav".equals(contentType)) {
                WavInfo info = wav(header);
                durationMs = info.durationMs();
                metadata.put("container", "wav");
                metadata.put("sampleRate", info.sampleRate());
                metadata.put("channels", info.channels());
                metadata.put("bitsPerSample", info.bitsPerSample());
                metadata.put("audioBytes", info.audioBytes());
            } else if ("audio/mpeg".equals(contentType)) {
                Mp3Info info = mp3(header, sizeBytes);
                durationMs = info.durationMs();
                metadata.put("container", "mp3");
                metadata.put("bitRateKbps", info.bitRateKbps());
                metadata.put("sampleRate", info.sampleRate());
                metadata.put("id3", info.id3());
            } else if ("video/webm".equals(contentType)) {
                metadata.put("container", "webm");
            } else if ("audio/ogg".equals(contentType) || "video/ogg".equals(contentType)) {
                metadata.put("container", "ogg");
            } else if ("video/x-msvideo".equals(contentType)) {
                metadata.put("container", "avi");
            } else if ("audio/aac".equals(contentType)) {
                metadata.put("container", "adts-aac");
            } else if (contentType.startsWith("video/") || "audio/mp4".equals(contentType)) {
                IsoBmffInfo info = isoBmff(header);
                durationMs = info.durationMs();
                width = info.width();
                height = info.height();
                metadata.put("container", "iso-bmff");
                if (info.timescale() != null) {
                    metadata.put("timescale", info.timescale());
                }
            }
            return new MaterialSourceParseResult("media-metadata-v1", contentType, "metadataOnly",
                    "", metadata.toString(), null, width, height, durationMs, "", List.of());
        } catch (IOException | RuntimeException exception) {
            throw new BusinessException(Code.MATERIAL_SOURCE_UNSUPPORTED, exception);
        }
    }

    /**
     * 只读取文件头和文件尾，兼顾常见 MP4 将 moov 原子放在文件尾的情况。
     * 不读取完整音视频文件，避免元数据探测把 500 MB 上传变成等量堆内存占用。
     */
    private byte[] probeBytes(Path file, long sizeBytes) throws IOException {
        long actualSize = Files.size(file);
        if (actualSize <= 0 || actualSize != sizeBytes) {
            throw new IOException("媒体文件大小在探测期间发生变化");
        }
        int firstLength = (int) Math.min(actualSize, HEADER_LIMIT);
        try (var channel = Files.newByteChannel(file)) {
            byte[] first = readAt(channel, 0L, firstLength);
            if (actualSize <= HEADER_LIMIT) {
                return first;
            }
            int tailLength = (int) Math.min(actualSize - firstLength, HEADER_LIMIT);
            byte[] tail = readAt(channel, actualSize - tailLength, tailLength);
            ByteArrayOutputStream combined = new ByteArrayOutputStream(first.length + tail.length);
            combined.write(first);
            combined.write(tail);
            return combined.toByteArray();
        }
    }

    private byte[] readAt(java.nio.channels.SeekableByteChannel channel, long position, int length)
            throws IOException {
        channel.position(position);
        ByteBuffer buffer = ByteBuffer.allocate(length);
        while (buffer.hasRemaining() && channel.read(buffer) >= 0) {
            // 处理非阻塞/分段读取，直到得到本次受限窗口的全部字节。
        }
        if (buffer.hasRemaining()) {
            throw new IOException("媒体文件读取不完整");
        }
        return buffer.array();
    }

    private WavInfo wav(byte[] bytes) {
        int offset = 12;
        int sampleRate = 0;
        int channels = 0;
        int bits = 0;
        long audioBytes = 0;
        long byteRate = 0;
        while (offset + 8 <= bytes.length) {
            String chunk = ascii(bytes, offset, 4);
            long length = uint32(bytes, offset + 4, ByteOrder.LITTLE_ENDIAN);
            if (length > Integer.MAX_VALUE || offset + 8L + length > bytes.length + 8L) {
                break;
            }
            int dataOffset = offset + 8;
            if ("fmt ".equals(chunk) && length >= 16 && dataOffset + 16 <= bytes.length) {
                channels = uint16(bytes, dataOffset + 2, ByteOrder.LITTLE_ENDIAN);
                sampleRate = (int) uint32(bytes, dataOffset + 4, ByteOrder.LITTLE_ENDIAN);
                byteRate = uint32(bytes, dataOffset + 8, ByteOrder.LITTLE_ENDIAN);
                bits = uint16(bytes, dataOffset + 14, ByteOrder.LITTLE_ENDIAN);
            } else if ("data".equals(chunk)) {
                audioBytes = length;
                break;
            }
            offset = dataOffset + (int) length + ((length & 1) == 1 ? 1 : 0);
        }
        Long duration = byteRate > 0 && audioBytes > 0 ? audioBytes * 1000L / byteRate : null;
        return new WavInfo(sampleRate, channels, bits, audioBytes, duration);
    }

    private Mp3Info mp3(byte[] bytes, long sizeBytes) {
        int offset = startsWith(bytes, "ID3".getBytes(StandardCharsets.US_ASCII)) && bytes.length >= 10
                ? 10 + synchsafe(bytes, 6) : 0;
        int bitRate = 0;
        int sampleRate = 0;
        if (offset + 4 <= bytes.length && (bytes[offset] & 0xFF) == 0xFF
                && (bytes[offset + 1] & 0xE0) == 0xE0) {
            int version = (bytes[offset + 1] >> 3) & 0x03;
            int layer = (bytes[offset + 1] >> 1) & 0x03;
            int bitRateIndex = (bytes[offset + 2] >> 4) & 0x0F;
            int sampleIndex = (bytes[offset + 2] >> 2) & 0x03;
            bitRate = mp3BitRate(version, layer, bitRateIndex);
            sampleRate = mp3SampleRate(version, sampleIndex);
        }
        Long duration = bitRate > 0 ? Math.max(0L, (sizeBytes - offset) * 8_000L / (bitRate * 1000L)) : null;
        return new Mp3Info(bitRate, sampleRate, duration, offset > 0);
    }

    private IsoBmffInfo isoBmff(byte[] bytes) {
        int atom = indexOf(bytes, "mvhd".getBytes(StandardCharsets.US_ASCII));
        Long duration = null;
        Long timescale = null;
        if (atom >= 4 && atom + 24 <= bytes.length) {
            int version = bytes[atom + 4] & 0xFF;
            if (version == 0 && atom + 24 <= bytes.length) {
                timescale = uint32(bytes, atom + 16, ByteOrder.BIG_ENDIAN);
                long rawDuration = uint32(bytes, atom + 20, ByteOrder.BIG_ENDIAN);
                duration = timescale > 0 ? rawDuration * 1000L / timescale : null;
            } else if (version == 1 && atom + 36 <= bytes.length) {
                timescale = uint32(bytes, atom + 28, ByteOrder.BIG_ENDIAN);
                long rawDuration = uint64(bytes, atom + 32, ByteOrder.BIG_ENDIAN);
                duration = timescale > 0 ? rawDuration * 1000L / timescale : null;
            }
        }
        return new IsoBmffInfo(duration, timescale, null, null);
    }

    private int mp3BitRate(int version, int layer, int index) {
        if (index <= 0 || index >= 15 || layer != 1) {
            return 0;
        }
        int[] table = version == 3
                ? new int[]{0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320}
                : new int[]{0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144};
        return table[index];
    }

    private int mp3SampleRate(int version, int index) {
        if (index >= 3) {
            return 0;
        }
        int[] base = {44100, 48000, 32000};
        int value = base[index];
        return version == 2 ? value / 2 : version == 0 ? value / 4 : value;
    }

    private int synchsafe(byte[] bytes, int offset) {
        return ((bytes[offset] & 0x7F) << 21) | ((bytes[offset + 1] & 0x7F) << 14)
                | ((bytes[offset + 2] & 0x7F) << 7) | (bytes[offset + 3] & 0x7F);
    }

    private int indexOf(byte[] bytes, byte[] needle) {
        outer:
        for (int index = 0; index <= bytes.length - needle.length; index++) {
            for (int item = 0; item < needle.length; item++) {
                if (bytes[index + item] != needle[item]) {
                    continue outer;
                }
            }
            return index;
        }
        return -1;
    }

    private long uint32(byte[] bytes, int offset, ByteOrder order) {
        if (offset < 0 || offset + 4 > bytes.length) {
            return 0;
        }
        return Integer.toUnsignedLong(ByteBuffer.wrap(bytes, offset, 4).order(order).getInt());
    }

    private int uint16(byte[] bytes, int offset, ByteOrder order) {
        if (offset < 0 || offset + 2 > bytes.length) {
            return 0;
        }
        return Short.toUnsignedInt(ByteBuffer.wrap(bytes, offset, 2).order(order).getShort());
    }

    private long uint64(byte[] bytes, int offset, ByteOrder order) {
        if (offset < 0 || offset + 8 > bytes.length) {
            return 0;
        }
        return ByteBuffer.wrap(bytes, offset, 8).order(order).getLong();
    }

    private boolean startsWith(byte[] value, byte[] prefix) {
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

    private String ascii(byte[] bytes, int offset, int length) {
        if (offset < 0 || offset + length > bytes.length) {
            return "";
        }
        return new String(bytes, offset, length, StandardCharsets.US_ASCII);
    }

    private record WavInfo(int sampleRate, int channels, int bitsPerSample, long audioBytes, Long durationMs) {
    }

    private record Mp3Info(int bitRateKbps, int sampleRate, Long durationMs, boolean id3) {
    }

    private record IsoBmffInfo(Long durationMs, Long timescale, Integer width, Integer height) {
    }
}
