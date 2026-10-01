package com.pip.studio.module.material.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.material.model.vo.ImmutableImageVO;
import com.pip.studio.module.material.model.vo.RegisteredImageSnapshotVO;
import com.pip.studio.module.material.model.form.RegisteredImagePreviewForm;
import com.pip.studio.module.material.model.form.RegisteredImageArchiveForm;
import jakarta.validation.Valid;
import com.pip.studio.module.material.service.ImmutableImageService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

/** 不可变图片 HTTP 适配，显式空间；不创建页面跳转或公开资源地址。 */
@Tag(name = "创作图片", description = "不可变图片上传、证据和受控字节读取")
@RestController
@RequestMapping("/material")
@RequiredArgsConstructor
public class ImmutableImageController {
    private final WorkspaceContextService workspaceContextService;
    private final ImmutableImageService imageService;

    @Operation(summary = "核对当前已登记图片", description = "仅解析同空间唯一素材，不访问外链，不读取原图字节")
    @PostMapping("/image/registered/preview")
    public ResponseEntity<BaseResult<RegisteredImageSnapshotVO>> registeredPreview(
            @Valid @RequestBody RegisteredImagePreviewForm form) {
        var result = imageService.previewRegisteredImage(context(form.workspaceId()), form.assetId(), form.reference());
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(BaseResultFactory.creatSuccessResult(RegisteredImageSnapshotVO.from(result)));
    }

    @Operation(summary = "归档已审阅的登记原图", description = "按精确 ID/摘要复制不可变原件，不修改旧素材、不发送")
    @PostMapping("/image/registered/archive")
    public ResponseEntity<BaseResult<ImmutableImageVO>> registeredArchive(
            @Valid @RequestBody RegisteredImageArchiveForm form) {
        var result = imageService.archiveLegacyImage(context(form.workspaceId()), form.assetId(),
                form.expectedSourceHash(), form.requestId());
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(BaseResultFactory.creatSuccessResult(ImmutableImageVO.from(result)));
    }

    @Operation(summary = "恢复原登记图片归档", description = "只读核对原 UUID、素材 ID 和摘要，不重新复制")
    @GetMapping("/image/registered/recovery")
    public ResponseEntity<BaseResult<ImmutableImageVO>> registeredRecovery(@Valid RegisteredImageArchiveForm form) {
        var result = imageService.recoverLegacyImage(context(form.workspaceId()), form.requestId(),
                form.assetId(), form.expectedSourceHash());
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(BaseResultFactory.creatSuccessResult(ImmutableImageVO.from(result)));
    }

    @Operation(summary = "上传不可变创作图片", description = "JPEG/PNG，最多 10 MB；同一 UUID 必须重传同一文件；不触发生成或发送")
    @PostMapping(value = "/image/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<BaseResult<ImmutableImageVO>> upload(@RequestParam Long workspaceId,
            @RequestParam String requestId, @RequestParam MultipartFile file) {
        var result = imageService.upload(context(workspaceId), requestId, file);
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(BaseResultFactory.creatSuccessResult(ImmutableImageVO.from(result)));
    }

    @Operation(summary = "读取不可变图片证据", description = "参数为明确空间与素材 ID，不返回对象 Key 或 URL")
    @GetMapping("/image/detail")
    public ResponseEntity<BaseResult<ImmutableImageVO>> detail(@RequestParam Long workspaceId, @RequestParam Long assetId) {
        var result = imageService.reference(context(workspaceId), assetId);
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(BaseResultFactory.creatSuccessResult(ImmutableImageVO.from(result)));
    }

    @Operation(summary = "恢复原图片上传结果", description = "按当前空间、原操作者和原 UUID 只读定位；未找到不等于原上传已失败")
    @GetMapping("/image/recovery")
    public ResponseEntity<BaseResult<ImmutableImageVO>> recover(@RequestParam Long workspaceId, @RequestParam String requestId) {
        var result = imageService.recover(context(workspaceId), requestId);
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(BaseResultFactory.creatSuccessResult(ImmutableImageVO.from(result)));
    }

    @Operation(summary = "分页读取不可变图片", description = "page 从 1 开始，最多 10000；size 为 1 至 50")
    @GetMapping("/image/list")
    public ResponseEntity<BaseResult<PageResponseVO<ImmutableImageVO>>> list(@RequestParam Long workspaceId,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        var result = imageService.list(context(workspaceId), page, size);
        var data = new PageResponseVO<>(result.getRecords().stream().map(ImmutableImageVO::from).toList(), result.getTotalCount());
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(BaseResultFactory.creatSuccessResult(data));
    }

    @Operation(summary = "读取不可变图片文件", description = "请求必须含明确空间、素材 ID 和已查看的 checksum；每次重新鉴权和校验原字节")
    @GetMapping("/image/file")
    public ResponseEntity<byte[]> file(@RequestParam Long workspaceId, @RequestParam Long assetId,
                                       @RequestParam String checksum) {
        var result = imageService.read(context(workspaceId), assetId, checksum);
        var disposition = ContentDisposition.attachment().filename(result.image().fileName(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.parseMediaType(result.image().contentType()))
                .contentLength(result.bytes().length).body(result.bytes());
    }

    private WorkspaceRequestContext context(Long workspaceId) {
        if (workspaceId == null || workspaceId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return workspaceContextService.resolveCurrent(workspaceId, "web");
    }
}
