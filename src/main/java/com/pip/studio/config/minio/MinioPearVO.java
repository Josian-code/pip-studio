package com.pip.studio.config.minio;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * MinIO 分片上传响应。
 */
@Data
@Schema(name = "MinioPearVO", description = "MinIO 分片上传响应")
public class MinioPearVO {

    /**
     * 文件在 MinIO 中的对象 Key。
     */
    @Schema(description = "文件在 MinIO 中的稳定对象 Key，完成分片时原样回传")
    private String fileMinioUrl;

    /**
     * MinIO 分片上传 ID。
     */
    @Schema(description = "MinIO 分片上传 ID，完成分片时原样回传")
    private String uploadId;

    /**
     * 分片上传 URL。
     */
    @Schema(description = "按分片编号升序返回的预签名 PUT URL")
    private List<PearUploadData> parts;

    /**
     * 单个文件分片上传信息。
     */
    @Data
    @Accessors(chain = true)
    @Schema(name = "MinioPearUploadData", description = "MinIO 单个文件分片上传信息")
    public static class PearUploadData {

        /**
         * 分片编号，从 1 开始。
         */
        @Schema(description = "分片编号，从 1 开始")
        private int parkNum;

        /**
         * 当前分片的预签名 PUT URL。
         */
        @Schema(description = "当前分片的预签名 PUT URL")
        private String uploadUrl;
    }
}
