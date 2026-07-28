package com.pip.studio.module.material.service;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.minio.MinioPearVO;
import com.pip.studio.config.minio.MinioUtils;
import com.pip.studio.module.material.model.vo.FilePreviewVO;
import com.pip.studio.module.material.model.vo.FileUploadVO;
import com.pip.studio.module.material.service.FileService.FileDownload;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FileServiceTest {

    @Mock
    private ObjectStorageService objectStorageService;
    @Mock
    private MinioUtils minioUtils;

    @Test
    void uploadFileStreamsToWorkspaceBusinessDirectoryAndReturnsCompleteUrl() {
        byte[] bytes = new byte[]{1, 2, 3};
        String storageKey = "pipfile/100/material/2026/07/10/uuid-plan.pdf";
        String fileUrl = "https://files.example.com/pip-studio/" + storageKey;
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "plan.pdf",
                "application/pdf",
                bytes
        );
        when(objectStorageService.createStorageKey(100L, "material", "plan.pdf"))
                .thenReturn(storageKey);
        when(minioUtils.publicUrl(storageKey)).thenReturn(fileUrl);

        FileUploadVO result = service().uploadFile(writeContext(), file, "material");

        assertThat(result.getFileName()).isEqualTo("uuid-plan.pdf");
        assertThat(result.getStorageKey()).isEqualTo(storageKey);
        assertThat(result.getFileUrl()).isEqualTo(fileUrl);
        verify(minioUtils).putObject(
                eq(storageKey),
                eq("application/pdf"),
                eq("plan.pdf"),
                any(InputStream.class),
                eq(3L)
        );
    }

    @Test
    void previewFileReturnsWorkspaceValidatedPublicUrl() {
        String storageKey = "pipfile/100/material/2026/07/10/uuid-plan.pdf";
        String fileUrl = "https://files.example.com/pip-studio/" + storageKey;
        when(objectStorageService.storageKey(100L, storageKey)).thenReturn(storageKey);
        when(minioUtils.publicUrl(storageKey)).thenReturn(fileUrl);

        FilePreviewVO result = service().previewFile(readContext(), storageKey);

        assertThat(result.getStorageKey()).isEqualTo(storageKey);
        assertThat(result.getFileUrl()).isEqualTo(fileUrl);
    }

    @Test
    void openDownloadReturnsObjectStreamMetadata() throws Exception {
        String storageKey = "pipfile/100/material/2026/07/10/uuid-plan.pdf";
        byte[] bytes = new byte[]{4, 5, 6};
        when(objectStorageService.storageKey(100L, storageKey)).thenReturn(storageKey);
        when(minioUtils.statObject(storageKey))
                .thenReturn(new MinioUtils.ObjectMetadata(
                        "application/pdf",
                        bytes.length,
                        "etag",
                        "原始方案.pdf"
                ));
        when(minioUtils.getObject(storageKey)).thenReturn(new ByteArrayInputStream(bytes));

        FileDownload result = service().openDownload(readContext(), storageKey);

        assertThat(result.fileName()).isEqualTo("原始方案.pdf");
        assertThat(result.contentType()).isEqualTo("application/pdf");
        assertThat(result.sizeBytes()).isEqualTo(3L);
        assertThat(result.inputStream().readAllBytes()).containsExactly(bytes);
    }

    @Test
    void openDownloadFallsBackToStoredNameWithoutGeneratedUuidForHistoricalObject() {
        String storageKey = "pipfile/100/material/2026/07/10/550e8400-e29b-41d4-a716-446655440000-plan.pdf";
        when(objectStorageService.storageKey(100L, storageKey)).thenReturn(storageKey);
        when(minioUtils.statObject(storageKey))
                .thenReturn(new MinioUtils.ObjectMetadata("application/pdf", 1L, "etag"));
        when(minioUtils.getObject(storageKey)).thenReturn(new ByteArrayInputStream(new byte[]{1}));

        FileDownload result = service().openDownload(readContext(), storageKey);

        assertThat(result.fileName()).isEqualTo("plan.pdf");
    }

    @Test
    void uploadFileRejectsUnknownBusinessType() {
        MockMultipartFile file = new MockMultipartFile("file", "plan.pdf", "application/pdf", new byte[]{1});

        assertThatThrownBy(() -> service().uploadFile(writeContext(), file, "unknown"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void deleteFileValidatesWorkspaceBeforeRemovingObject() {
        String fileUrl = "https://files.example.com/pip-studio/pipfile/100/material/uuid-plan.pdf";
        String storageKey = "pipfile/100/material/uuid-plan.pdf";
        when(objectStorageService.storageKey(100L, fileUrl)).thenReturn(storageKey);
        when(minioUtils.removeObject(storageKey)).thenReturn(true);

        service().deleteFile(writeContext(), fileUrl);

        verify(minioUtils).removeObject(storageKey);
    }

    @Test
    void createCutUrlReturnsReferenceCompatibleMultipartFields() {
        String storageKey = "pipfile/100/material/2026/07/15/uuid-plan.pdf";
        MinioPearVO multipart = new MinioPearVO();
        multipart.setFileMinioUrl(storageKey);
        multipart.setUploadId("upload-1");
        multipart.setParts(List.of(
                new MinioPearVO.PearUploadData()
                        .setParkNum(1)
                        .setUploadUrl("https://upload.example.com/part-1"),
                new MinioPearVO.PearUploadData()
                        .setParkNum(2)
                        .setUploadUrl("https://upload.example.com/part-2")
        ));
        when(objectStorageService.createStorageKey(
                100L,
                "material",
                "plan.pdf"
        )).thenReturn(storageKey);
        when(minioUtils.createMultipartUploadUrl(
                2,
                storageKey,
                "application/pdf",
                "plan.pdf"
        )).thenReturn(multipart);

        MinioPearVO result = service().createCutUrl(
                writeContext(),
                2,
                "plan.pdf",
                "application/pdf",
                "material"
        );

        assertThat(result.getFileMinioUrl()).isEqualTo(storageKey);
        assertThat(result.getUploadId()).isEqualTo("upload-1");
        assertThat(result.getParts())
                .extracting(MinioPearVO.PearUploadData::getParkNum)
                .containsExactly(1, 2);
    }

    @Test
    void createCutUrlRejectsInvalidCountFilenameContentTypeAndBusinessType() {
        FileService service = service();

        assertThatThrownBy(() -> service.createCutUrl(
                writeContext(), 0, "plan.pdf", "application/pdf", "material"
        )).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.createCutUrl(
                writeContext(), 1001, "plan.pdf", "application/pdf", "material"
        )).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.createCutUrl(
                writeContext(), 2, "../plan.pdf", "application/pdf", "material"
        )).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.createCutUrl(
                writeContext(), 2, "plan.pdf", "not a mime", "material"
        )).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.createCutUrl(
                writeContext(), 2, "plan.pdf", "application/pdf", "unknown"
        )).isInstanceOf(BusinessException.class);
    }

    @Test
    void completeCutReturnsMergedFileAndDelegatesWorkspaceValidation() {
        String storageKey = "pipfile/100/material/2026/07/15/uuid-plan.pdf";
        String completedFileUrl = "/pip-studio/" + storageKey;
        String fileUrl = "https://files.example.com/pip-studio/" + storageKey;
        when(objectStorageService.storageKey(
                100L,
                storageKey
        )).thenReturn(storageKey);
        when(minioUtils.completeMultipart(
                2,
                storageKey,
                "application/pdf",
                "upload-1"
        )).thenReturn(completedFileUrl);
        when(objectStorageService.storageKey(100L, completedFileUrl)).thenReturn(storageKey);
        when(minioUtils.publicUrl(storageKey)).thenReturn(fileUrl);

        FileUploadVO result = service().completeCut(
                writeContext(),
                2,
                storageKey,
                "application/pdf",
                "upload-1"
        );

        assertThat(result.getFileName()).isEqualTo("uuid-plan.pdf");
        assertThat(result.getStorageKey()).isEqualTo(storageKey);
        assertThat(result.getFileUrl()).isEqualTo(fileUrl);
    }

    @Test
    void completeCutRejectsBlankUploadId() {
        assertThatThrownBy(() -> service().completeCut(
                writeContext(),
                2,
                "pipfile/100/material/file.bin",
                "application/octet-stream",
                " "
        )).isInstanceOf(BusinessException.class);
    }

    private FileService service() {
        return new FileService(objectStorageService, minioUtils);
    }

    private WorkspaceRequestContext writeContext() {
        return context(List.of("material.write"));
    }

    private WorkspaceRequestContext readContext() {
        return context(List.of("material.read"));
    }

    private WorkspaceRequestContext context(List<String> permissions) {
        return WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .operatorUserId(9L)
                .permissions(permissions)
                .requestSource("test")
                .traceId("trace")
                .build();
    }
}
