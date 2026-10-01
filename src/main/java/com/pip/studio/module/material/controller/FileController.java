package com.pip.studio.module.material.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.minio.MinioPearVO;
import com.pip.studio.module.material.model.vo.FileUploadVO;
import com.pip.studio.module.material.service.FileService;
import com.pip.studio.module.material.service.FileService.FileDownload;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 统一文件接口，负责普通上传、分片上传和下载。
 */
@Tag(name = "文件服务", description = "工作空间文件上传、分片上传、下载和删除接口")
@RestController
@RequestMapping("/file")
@RequiredArgsConstructor
public class FileController {

    private final WorkspaceContextService workspaceContextService;
    private final FileService fileService;

    /**
     * 上传文件到当前工作空间。
     *
     * @param file         上传文件
     * @param businessType 文件业务类型
     * @return 文件名、稳定对象 Key 和同源访问路径
     */
    @Operation(summary = "文件上传")
    @PostMapping(value = "/uploadFile", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BaseResult<FileUploadVO> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam("businessType") String businessType
    ) {
        return BaseResultFactory.creatSuccessResult(fileService.uploadFile(context(), file, businessType));
    }

    /**
     * 上传指定空间的创作资料，不解析文件、不生成内容。
     *
     * @param workspaceId 明确空间，避免多窗口会话空间变化影响对象归属
     * @param file 用户选择的资料
     * @return 现有文件服务的稳定对象引用，是否可作为证据由来源读取阶段核验
     */
    @Operation(summary = "上传创作资料")
    @PostMapping(value = "/creationUpload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BaseResult<FileUploadVO> uploadCreationFile(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam("file") MultipartFile file
    ) {
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return BaseResultFactory.creatSuccessResult(fileService.uploadCreationFile(
                workspaceContextService.resolveCurrent(workspaceId, "web"), file));
    }

    /**
     * 删除当前工作空间内的直接上传对象。
     *
     * @param fileUrl 上传接口返回的完整 URL 或稳定对象 Key
     * @return 空成功响应
     */
    @Operation(summary = "删除文件")
    @PostMapping("/deleteFile")
    public BaseResult<?> deleteFile(@RequestParam("fileUrl") String fileUrl) {
        fileService.deleteFile(context(), fileUrl);
        return BaseResultFactory.creatEmptySuccessResult();
    }

    /**
     * 创建文件分片上传预签名 URL。
     */
    @Operation(summary = "创建文件分片上传地址")
    @PostMapping("/createCutUrl")
    public BaseResult<MinioPearVO> createCutUrl(
            @RequestParam("chunkNum") Integer chunkNum,
            @RequestParam("originalFileName") String originalFileName,
            @RequestParam("contentType") String contentType,
            @RequestParam("businessType") String businessType
    ) {
        return BaseResultFactory.creatSuccessResult(fileService.createCutUrl(
                context(),
                chunkNum,
                originalFileName,
                contentType,
                businessType
        ));
    }

    /**
     * 合并已经上传完成的文件分片。
     */
    @Operation(summary = "合并文件分片")
    @PostMapping("/completeCut")
    public BaseResult<FileUploadVO> completeCut(
            @RequestParam("chunkNum") Integer chunkNum,
            @RequestParam("fileMinioUrl") String fileMinioUrl,
            @RequestParam("contentType") String contentType,
            @RequestParam("uploadId") String uploadId
    ) {
        return BaseResultFactory.creatSuccessResult(fileService.completeCut(
                context(),
                chunkNum,
                fileMinioUrl,
                contentType,
                uploadId
        ));
    }

    /**
     * 下载当前工作空间文件。
     *
     * @param storageKey 数据库保存的稳定对象 Key
     * @return 文件下载流
     */
    @Operation(summary = "文件下载")
    @GetMapping("/downloadFile")
    public ResponseEntity<StreamingResponseBody> downloadFile(@RequestParam("storageKey") String storageKey) {
        FileDownload download = fileService.openDownload(context(), storageKey);
        StreamingResponseBody body = outputStream -> {
            try (InputStream input = download.inputStream()) {
                input.transferTo(outputStream);
                outputStream.flush();
            }
        };
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(download.fileName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(mediaType(download.contentType()))
                .contentLength(download.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(body);
    }

    private MediaType mediaType(String value) {
        try {
            return MediaType.parseMediaType(value);
        } catch (Exception ignored) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }

    private WorkspaceRequestContext context() {
        return workspaceContextService.resolveCurrent("web");
    }
}
