package com.pip.studio.module.content.service;

import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.ai.model.dto.ModelProfileSnapshot;
import com.pip.studio.module.ai.service.ImageModelRuntimeService;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.material.service.MediaStorageService;
import com.pip.studio.module.material.service.MediaStorageService.StoredMedia;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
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
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContentStickerServiceStorageTest {

    static {
        System.setProperty("java.awt.headless", "true");
    }

    @Mock
    private PlatformAccountService platformAccountService;
    @Mock
    private ImageModelRuntimeService imageModelRuntimeService;
    @Mock
    private ContentService contentApplicationService;
    @Mock
    private WorkspaceService workspaceApplicationService;
    @Mock
    private CommandService commandApplicationService;
    @Mock
    private BillingService billingApplicationService;
    @Mock
    private MediaStorageService mediaStorageService;

    @Test
    void uploadStickerImageStoresMultipartBytesDirectly() throws Exception {
        byte[] bytes = pngBytes(640, 800);
        MockMultipartFile file = new MockMultipartFile("image", "运营 贴图.png", "image/png", bytes);
        when(workspaceApplicationService.ensureDefaultWorkspaceId(user().userId(), user().name())).thenReturn(100L);
        when(platformAccountService.activeShell(user().userId())).thenReturn(account());
        when(mediaStorageService.storeMediaBytes(
                eq(100L),
                eq("stickers/uploadedStickerImage"),
                anyString(),
                any(byte[].class),
                eq("image/png")
        )).thenAnswer(invocation -> new StoredMedia(
                "http://localhost:19000/pip-studio/pipfile/100/stickers/uploaded-sticker-image/2026/07/10/" + invocation.getArgument(2),
                "object_storage",
                "pipfile/100/stickers/uploaded-sticker-image/2026/07/10/" + invocation.getArgument(2),
                "sha256-value",
                (long) ((byte[]) invocation.getArgument(3)).length,
                "image/png"
        ));

        ContentStickerService.StickerPostResult<?> result = service().uploadStickerImage(user(), file);

        assertThat(result.success()).isTrue();
        ArgumentCaptor<String> fileNameCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<byte[]> bytesCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(mediaStorageService).storeMediaBytes(
                eq(100L),
                eq("stickers/uploadedStickerImage"),
                fileNameCaptor.capture(),
                bytesCaptor.capture(),
                eq("image/png")
        );
        assertThat(fileNameCaptor.getValue()).contains("运营-贴图").endsWith(".png");
        assertThat(bytesCaptor.getValue()).containsExactly(bytes);
        verify(contentApplicationService).recordStickerImageAsset(
                eq(user()),
                eq(account()),
                eq(null),
                eq("uploadedStickerImage"),
                eq("运营 贴图.png"),
                eq("image/png"),
                eq((long) bytes.length),
                eq(""),
                eq("object_storage"),
                eq("pipfile/100/stickers/uploaded-sticker-image/2026/07/10/" + fileNameCaptor.getValue()),
                eq("sha256-value"),
                eq(640),
                eq(800)
        );
    }

    @Test
    void generateStickerImageStoresNormalizedPngBytesDirectly() throws Exception {
        byte[] generatedBytes = pngBytes(512, 512);
        when(imageModelRuntimeService.ready(user())).thenReturn(true);
        when(imageModelRuntimeService.generateStickerImage(eq(user()), anyString(), eq("1280x1707"))).thenReturn(generatedBytes);
        when(imageModelRuntimeService.resolveActiveImageProfile(user())).thenReturn(new ModelProfileSnapshot("", "", "openai", "", "gpt-image-1", "", ""));
        when(workspaceApplicationService.ensureDefaultWorkspaceId(user().userId(), user().name())).thenReturn(100L);
        when(commandApplicationService.createCommandRef(any(WorkspaceRequestContext.class), any(CommandCreateForm.class))).thenReturn(command());
        when(mediaStorageService.storeMediaBytes(
                eq(100L),
                eq("stickers/generatedStickerImage"),
                anyString(),
                any(byte[].class),
                eq("image/png")
        )).thenAnswer(invocation -> new StoredMedia(
                "http://localhost:19000/pip-studio/pipfile/100/stickers/generated-sticker-image/2026/07/10/" + invocation.getArgument(2),
                "object_storage",
                "pipfile/100/stickers/generated-sticker-image/2026/07/10/" + invocation.getArgument(2),
                "sha256-value",
                (long) ((byte[]) invocation.getArgument(3)).length,
                "image/png"
        ));

        ContentStickerService.StickerPostResult<?> result = service().generateStickerImageForAccount(
                user(),
                account(),
                new ContentStickerService.StickerImageRequest(null, 700L, "生成一张增长主题贴图", "1280:1707")
        );

        assertThat(result.success()).isTrue();
        ArgumentCaptor<byte[]> bytesCaptor = ArgumentCaptor.forClass(byte[].class);
        ArgumentCaptor<String> fileNameCaptor = ArgumentCaptor.forClass(String.class);
        verify(mediaStorageService).storeMediaBytes(
                eq(100L),
                eq("stickers/generatedStickerImage"),
                fileNameCaptor.capture(),
                bytesCaptor.capture(),
                eq("image/png")
        );
        assertThat(imageSize(bytesCaptor.getValue())).isEqualTo("1280x1707");
        verify(contentApplicationService).recordStickerImageAsset(
                eq(user()),
                eq(account()),
                eq(700L),
                eq("generatedStickerImage"),
                anyString(),
                eq("image/png"),
                eq((long) bytesCaptor.getValue().length),
                eq("生成一张增长主题贴图"),
                eq("object_storage"),
                eq("pipfile/100/stickers/generated-sticker-image/2026/07/10/" + fileNameCaptor.getValue()),
                eq("sha256-value"),
                eq(1280),
                eq(1707)
        );
        verify(billingApplicationService).recordActualUsage(
                any(WorkspaceRequestContext.class),
                eq(command().commandId()),
                eq(0L),
                eq("image"),
                eq("stickerImageGeneration"),
                eq("openai"),
                eq("gpt-image-1"),
                eq("image"),
                eq(units("1")),
                eq(units("1")),
                eq(units("1")),
                eq("sticker.image.generate"),
                any(),
                eq("")
        );
    }

    private ContentStickerService service() {
        return new ContentStickerService(
                platformAccountService,
                null,
                null,
                imageModelRuntimeService,
                null,
                contentApplicationService,
                null,
                workspaceApplicationService,
                commandApplicationService,
                billingApplicationService,
                mediaStorageService,
                null
        );
    }

    private UserRefDTO user() {
        return new UserRefDTO(9L, "owner", "owner", true);
    }

    private PlatformAccountShellDTO account() {
        return PlatformAccountShellDTO.builder()
                .id(200L)
                .workspaceId(100L)
                .platformKey("wechat_mp")
                .platformLabel("微信公众号")
                .name("增长研究所")
                .active(true)
                .topics(List.of("AI", "增长"))
                .styleProfile("清晰")
                .build();
    }

    private CommandRefDTO command() {
        return new CommandRefDTO(
                900L,
                100L,
                9L,
                200L,
                "content.generate_media",
                "web",
                "",
                "approved",
                false,
                "normal",
                null,
                "{}",
                null,
                "{}",
                0L,
                "{}",
                "",
                "",
                "trace-command",
                null,
                null,
                "{}"
        );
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
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        return image.getWidth() + "x" + image.getHeight();
    }

    private static BigDecimal units(String value) {
        return new BigDecimal(value).setScale(6);
    }
}
