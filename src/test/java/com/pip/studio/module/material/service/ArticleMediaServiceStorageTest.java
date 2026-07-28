package com.pip.studio.module.material.service;

import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.ai.service.ImageModelRuntimeService;
import com.pip.studio.module.content.model.dto.ArticleMediaContextDTO;
import com.pip.studio.module.content.model.form.ArticleInlineImageGenerateForm;
import com.pip.studio.module.content.service.ArticleEditorService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.material.service.MediaStorageService.StoredMedia;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArticleMediaServiceStorageTest {

    static {
        System.setProperty("java.awt.headless", "true");
    }

    @Mock
    private PlatformAccountService platformAccountService;
    @Mock
    private ImageModelRuntimeService imageModelRuntimeService;
    @Mock
    private ArticleEditorService articleEditorService;
    @Mock
    private ContentService contentService;
    @Mock
    private UserService userService;
    @Mock
    private WorkspaceService workspaceService;
    @Mock
    private MediaStorageService mediaStorageService;

    @Test
    void uploadInlineImageStoresMultipartBytesDirectly() throws Exception {
        byte[] bytes = pngBytes(4, 3);
        MockMultipartFile file = new MockMultipartFile("image", "inline card.png", "image/png", bytes);
        when(contentService.findOwnedArticleMediaContext(9L, 801L)).thenReturn(article());
        when(platformAccountService.activeShell(9L)).thenReturn(account());
        when(workspaceService.ensureDefaultWorkspaceId(9L, "owner")).thenReturn(100L);
        when(mediaStorageService.storeMediaBytes(
                eq(100L),
                eq("articleInlineUpload"),
                anyString(),
                any(byte[].class),
                eq("image/png")
        )).thenAnswer(invocation -> new StoredMedia(
                "http://localhost:19000/pip-studio/pipfile/100/article-inline-upload/2026/07/10/" + invocation.getArgument(2),
                "object_storage",
                "pipfile/100/article-inline-upload/2026/07/10/" + invocation.getArgument(2),
                "sha256-value",
                (long) bytes.length,
                "image/png"
        ));

        ArticleMediaService.ArticleMediaResult<?> result = service().uploadInlineImage(user(), 801L, file);

        assertThat(result.success()).isTrue();
        ArgumentCaptor<String> fileNameCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<byte[]> bytesCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(mediaStorageService).storeMediaBytes(
                eq(100L),
                eq("articleInlineUpload"),
                fileNameCaptor.capture(),
                bytesCaptor.capture(),
                eq("image/png")
        );
        assertThat(fileNameCaptor.getValue()).contains("inline-card").endsWith(".png");
        assertThat(bytesCaptor.getValue()).containsExactly(bytes);
    }

    @Test
    void generateCoverStoresNormalizedBytesAndUpdatesArticleCover() throws Exception {
        byte[] generatedBytes = pngBytes(1200, 600);
        when(contentService.requireArticleMediaContext(801L)).thenReturn(article());
        when(userService.userRef(9L)).thenReturn(user());
        when(imageModelRuntimeService.ready(user())).thenReturn(true);
        when(imageModelRuntimeService.generateArticleCoverImage(eq(user()), anyString())).thenReturn(generatedBytes);
        when(workspaceService.ensureDefaultWorkspaceId(9L, "owner")).thenReturn(100L);
        when(mediaStorageService.storeMediaBytes(
                eq(100L),
                eq("articleCoverGenerated"),
                anyString(),
                any(byte[].class),
                eq("image/png")
        )).thenAnswer(invocation -> new StoredMedia(
                "http://localhost:19000/pip-studio/pipfile/100/article-cover-generated/2026/07/10/" + invocation.getArgument(2),
                "object_storage",
                "pipfile/100/article-cover-generated/2026/07/10/" + invocation.getArgument(2),
                "sha256-value",
                (long) ((byte[]) invocation.getArgument(3)).length,
                "image/png"
        ));

        String coverKey = service().generateCoverForArticle(801L, "极简封面", "增长复盘");

        ArgumentCaptor<String> fileNameCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<byte[]> bytesCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(mediaStorageService).storeMediaBytes(
                eq(100L),
                eq("articleCoverGenerated"),
                fileNameCaptor.capture(),
                bytesCaptor.capture(),
                eq("image/png")
        );
        assertThat(fileNameCaptor.getValue()).startsWith("article-801-").endsWith(".png");
        assertThat(imageSize(bytesCaptor.getValue())).isEqualTo("900x383");
        assertThat(coverKey).isEqualTo(
                "pipfile/100/article-cover-generated/2026/07/10/" + fileNameCaptor.getValue()
        );
        verify(contentService).updateArticleCover(801L, coverKey);
    }

    private ArticleMediaService service() {
        return new ArticleMediaService(
                platformAccountService,
                imageModelRuntimeService,
                articleEditorService,
                contentService,
                userService,
                workspaceService,
                mediaStorageService,
                null
        );
    }

    private ArticleMediaContextDTO article() {
        return new ArticleMediaContextDTO(
                801L,
                100L,
                9L,
                200L,
                "增长复盘",
                "draft",
                "",
                "{}",
                "",
                "",
                "",
                "<p>正文</p>",
                "",
                "{}",
                "",
                "",
                null
        );
    }

    private PlatformAccountShellDTO account() {
        return PlatformAccountShellDTO.builder()
                .id(200L)
                .workspaceId(100L)
                .name("公众号")
                .topics(List.of("AI", "增长"))
                .styleProfile("清晰")
                .build();
    }

    private UserRefDTO user() {
        return new UserRefDTO(9L, "owner", "owner", true);
    }

    private byte[] pngBytes(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    private String imageSize(byte[] bytes) throws Exception {
        BufferedImage image = ImageIO.read(new java.io.ByteArrayInputStream(bytes));
        return image.getWidth() + "x" + image.getHeight();
    }
}
