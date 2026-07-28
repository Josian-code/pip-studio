package com.pip.studio.module.material.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.config.minio.MinioPearVO;
import com.pip.studio.module.material.model.vo.FilePreviewVO;
import com.pip.studio.module.material.model.vo.FileUploadVO;
import com.pip.studio.module.material.service.FileService;
import com.pip.studio.module.material.service.FileService.FileDownload;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FileControllerTest {

    @Mock
    private WorkspaceContextService workspaceContextService;
    @Mock
    private FileService fileService;

    @Test
    void uploadAndPreviewReturnCompletePublicUrl() {
        WorkspaceRequestContext context = context();
        MockMultipartFile file = new MockMultipartFile("file", "plan.pdf", "application/pdf", new byte[]{1});
        String storageKey = "pipfile/100/material/2026/07/10/uuid-plan.pdf";
        String fileUrl = "https://files.example.com/pip-studio/" + storageKey;
        when(workspaceContextService.resolveCurrent("web")).thenReturn(context);
        when(fileService.uploadFile(context, file, "material")).thenReturn(FileUploadVO.builder()
                .fileName("uuid-plan.pdf")
                .storageKey(storageKey)
                .fileUrl(fileUrl)
                .build());
        when(fileService.previewFile(context, storageKey)).thenReturn(FilePreviewVO.builder()
                .storageKey(storageKey)
                .fileUrl(fileUrl)
                .build());

        BaseResult<FileUploadVO> upload = controller().uploadFile(file, "material");
        BaseResult<FilePreviewVO> preview = controller().viewFile(storageKey);

        assertThat(upload.getData().getFileName()).isEqualTo("uuid-plan.pdf");
        assertThat(upload.getData().getStorageKey()).isEqualTo(storageKey);
        assertThat(upload.getData().getFileUrl()).isEqualTo(fileUrl);
        assertThat(preview.getData().getStorageKey()).isEqualTo(storageKey);
        assertThat(preview.getData().getFileUrl()).isEqualTo(fileUrl);
    }

    @Test
    void downloadStreamsFileWithUtf8Disposition() throws Exception {
        WorkspaceRequestContext context = context();
        byte[] bytes = new byte[]{1, 2, 3};
        String storageKey = "pipfile/100/material/2026/07/10/uuid-plan.pdf";
        when(workspaceContextService.resolveCurrent("web")).thenReturn(context);
        when(fileService.openDownload(context, storageKey)).thenReturn(new FileDownload(
                new ByteArrayInputStream(bytes),
                "原始方案.pdf",
                "application/pdf",
                bytes.length
        ));

        ResponseEntity<StreamingResponseBody> response = controller().downloadFile(storageKey);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        response.getBody().writeTo(output);

        assertThat(response.getHeaders().getContentType().toString()).isEqualTo("application/pdf");
        assertThat(response.getHeaders().getContentLength()).isEqualTo(3L);
        assertThat(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains("attachment")
                .contains("UTF-8");
        assertThat(ContentDisposition.parse(
                response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)
        ).getFilename()).isEqualTo("原始方案.pdf");
        assertThat(output.toByteArray()).containsExactly(bytes);
    }

    @Test
    void deleteFileUsesCurrentWorkspaceContext() {
        WorkspaceRequestContext context = context();
        String fileUrl = "https://files.example.com/pip-studio/pipfile/100/material/uuid-plan.pdf";
        when(workspaceContextService.resolveCurrent("web")).thenReturn(context);

        controller().deleteFile(fileUrl);

        verify(fileService).deleteFile(context, fileUrl);
    }

    @Test
    void multipartEndpointsUseCurrentWorkspaceContext() {
        WorkspaceRequestContext context = context();
        String storageKey = "pipfile/100/material/2026/07/15/uuid-plan.pdf";
        MinioPearVO multipart = new MinioPearVO();
        multipart.setFileMinioUrl(storageKey);
        multipart.setUploadId("upload-1");
        multipart.setParts(List.of(new MinioPearVO.PearUploadData()
                .setParkNum(1)
                .setUploadUrl("https://upload.example.com/part-1")));
        FileUploadVO completed = FileUploadVO.builder()
                .fileName("uuid-plan.pdf")
                .storageKey(storageKey)
                .fileUrl("https://files.example.com/pip-studio/" + storageKey)
                .build();
        when(workspaceContextService.resolveCurrent("web")).thenReturn(context);
        when(fileService.createCutUrl(context, 1, "plan.pdf", "application/pdf", "material"))
                .thenReturn(multipart);
        when(fileService.completeCut(context, 1, storageKey, "application/pdf", "upload-1"))
                .thenReturn(completed);

        BaseResult<MinioPearVO> created = controller().createCutUrl(
                1,
                "plan.pdf",
                "application/pdf",
                "material"
        );
        BaseResult<FileUploadVO> merged = controller().completeCut(
                1,
                storageKey,
                "application/pdf",
                "upload-1"
        );

        assertThat(created.getData().getFileMinioUrl()).isEqualTo(storageKey);
        assertThat(created.getData().getParts().getFirst().getParkNum()).isEqualTo(1);
        assertThat(merged.getData().getStorageKey()).isEqualTo(storageKey);
    }

    @Test
    void multipartWriteEndpointsUsePost() throws NoSuchMethodException {
        Method create = FileController.class.getDeclaredMethod(
                "createCutUrl",
                Integer.class,
                String.class,
                String.class,
                String.class
        );
        Method complete = FileController.class.getDeclaredMethod(
                "completeCut",
                Integer.class,
                String.class,
                String.class,
                String.class
        );

        assertThat(create.getAnnotation(PostMapping.class).value()).containsExactly("/createCutUrl");
        assertThat(complete.getAnnotation(PostMapping.class).value()).containsExactly("/completeCut");
    }

    private FileController controller() {
        return new FileController(workspaceContextService, fileService);
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .operatorUserId(9L)
                .requestSource("test")
                .traceId("trace")
                .build();
    }
}
