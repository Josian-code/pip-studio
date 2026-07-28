package com.pip.studio.module.material.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.material.entity.TbMediaAsset;
import com.pip.studio.module.material.mapper.TbMediaAssetMapper;
import com.pip.studio.module.material.model.vo.FilePreviewVO;
import com.pip.studio.module.material.model.vo.MaterialAssetVO;
import com.pip.studio.module.material.service.MediaStorageService.StoredMedia;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MediaAssetServiceTest {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    static {
        System.setProperty("java.awt.headless", "true");
    }

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        if (TableInfoHelper.getTableInfo(TbMediaAsset.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbMediaAsset.class);
        }
    }

    @Mock
    private TbMediaAssetMapper mediaAssetMapper;
    @Mock
    private MediaStorageService mediaStorageService;
    @Mock
    private FileService fileService;
    @Mock
    private ObjectStorageService objectStorageService;

    @Test
    void listContentMediaAssetsFiltersByWorkspaceAndContentItem() {
        service().listContentMediaAssets(100L, 1000L);

        ArgumentCaptor<LambdaQueryWrapper> queryCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(mediaAssetMapper).selectList(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getCustomSqlSegment())
                .contains("f_workspace_id")
                .contains("f_content_item_id");
    }

    @Test
    void upsertMediaAssetPersistsObjectStorageMetadata() {
        String storageKey = "pipfile/100/content/stickers/2026/07/10/image.png";
        String publicUrl = "http://localhost:19000/pip-studio/pipfile/100/content/stickers/2026/07/10/image.png";
        when(objectStorageService.storageKey(100L, storageKey)).thenReturn(storageKey);
        when(mediaAssetMapper.selectOne(any())).thenReturn(null);
        when(mediaAssetMapper.insert(any(TbMediaAsset.class))).thenAnswer(invocation -> {
            TbMediaAsset asset = invocation.getArgument(0);
            asset.setId(5000L);
            return 1;
        });

        TbMediaAsset result = service().upsertMediaAsset(
                context(),
                1000L,
                "image",
                "generatedStickerImage",
                "image.png",
                "image/png",
                1024L,
                "生成一张增长主题贴图",
                "minio",
                storageKey,
                "sha256-value",
                1280,
                1707
        );

        ArgumentCaptor<TbMediaAsset> assetCaptor = ArgumentCaptor.forClass(TbMediaAsset.class);
        verify(mediaAssetMapper).insert(assetCaptor.capture());
        TbMediaAsset asset = assetCaptor.getValue();
        assertThat(result).isSameAs(asset);
        assertThat(asset.getId()).isEqualTo(5000L);
        assertThat(asset.getWorkspaceId()).isEqualTo(100L);
        assertThat(asset.getContentItemId()).isEqualTo(1000L);
        assertThat(asset.getPlatformAccountId()).isEqualTo(200L);
        assertThat(asset.getSourceType()).isEqualTo("generatedStickerImage");
        assertThat(asset.getStorageKind()).isEqualTo("object_storage");
        assertThat(asset.getStorageKey()).isEqualTo(storageKey);
        assertThat(asset.getChecksum()).isEqualTo("sha256-value");
        assertThat(asset.getWidth()).isEqualTo(1280);
        assertThat(asset.getHeight()).isEqualTo(1707);
        assertThat(asset.getPrompt()).isEqualTo("生成一张增长主题贴图");
        JsonNode metaJson = readJson(asset.getMetaJson());
        assertThat(metaJson.path("source").path("sourceCategory").asText()).isEqualTo("generated");
        assertThat(metaJson.path("storage").path("storageKind").asText()).isEqualTo("object_storage");
        assertThat(metaJson.path("storage").has("publicUrl")).isFalse();
        assertThat(metaJson.path("derivative").path("variant").asText()).isEqualTo("stickerImage");
        assertThat(metaJson.path("rights").path("copyrightStatus").asText()).isEqualTo("aiGenerated");
        assertThat(metaJson.path("rights").path("usageScope").asText()).isEqualTo("workspaceContent");
    }

    @Test
    void upsertMediaAssetPreservesExistingRightsMetadata() {
        TbMediaAsset existing = new TbMediaAsset();
        existing.setId(5000L);
        existing.setSourceType("uploadedCoverImage");
        existing.setMetaJson("""
                {
                  "rights": {
                    "license": "customLicense",
                    "sourceAttribution": "original asset provider",
                    "usageScope": "brandAsset"
                  }
                }
                """);
        when(mediaAssetMapper.selectOne(any())).thenReturn(existing);

        TbMediaAsset result = service().upsertMediaAsset(
                context(),
                1000L,
                "image",
                "uploadedCoverImage",
                "uploaded.png",
                "image/png",
                2048L,
                "",
                "external",
                "https://cdn.example.com/uploaded.png",
                "",
                900,
                500
        );

        ArgumentCaptor<TbMediaAsset> assetCaptor = ArgumentCaptor.forClass(TbMediaAsset.class);
        verify(mediaAssetMapper).updateById(assetCaptor.capture());
        TbMediaAsset asset = assetCaptor.getValue();
        assertThat(result).isSameAs(asset);
        JsonNode metaJson = readJson(asset.getMetaJson());
        assertThat(metaJson.path("rights").path("copyrightStatus").asText()).isEqualTo("userProvided");
        assertThat(metaJson.path("rights").path("license").asText()).isEqualTo("customLicense");
        assertThat(metaJson.path("rights").path("sourceAttribution").asText()).isEqualTo("original asset provider");
        assertThat(metaJson.path("rights").path("usageScope").asText()).isEqualTo("brandAsset");
    }

    @Test
    void uploadMaterialAssetStoresMultipartBytesWithoutSavingLocalFile() throws Exception {
        byte[] bytes = pngBytes(3, 2);
        MockMultipartFile file = new MockMultipartFile("file", "avatar card.png", "image/png", bytes);
        when(mediaStorageService.storeMediaBytes(
                eq(100L),
                eq("materialAssetUpload"),
                any(String.class),
                any(byte[].class),
                eq("image/png")
        )).thenAnswer(invocation -> new StoredMedia(
                "http://localhost:19000/pip-studio/pipfile/100/material-asset-upload/2026/07/10/" + invocation.getArgument(2),
                "object_storage",
                "pipfile/100/material-asset-upload/2026/07/10/" + invocation.getArgument(2),
                "sha256-value",
                (long) bytes.length,
                "image/png"
        ));
        when(objectStorageService.storageKey(eq(100L), any(String.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));
        when(objectStorageService.previewUrl(eq(100L), any(String.class)))
                .thenAnswer(invocation -> "http://localhost:19000/pip-studio/" + invocation.getArgument(1));
        when(mediaAssetMapper.selectOne(any())).thenReturn(null);
        when(mediaAssetMapper.insert(any(TbMediaAsset.class))).thenAnswer(invocation -> {
            TbMediaAsset asset = invocation.getArgument(0);
            asset.setId(6000L);
            return 1;
        });

        MaterialAssetVO result = service().uploadMaterialAsset(context(), file);

        ArgumentCaptor<String> fileNameCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<byte[]> bytesCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(mediaStorageService).storeMediaBytes(
                eq(100L),
                eq("materialAssetUpload"),
                fileNameCaptor.capture(),
                bytesCaptor.capture(),
                eq("image/png")
        );
        assertThat(bytesCaptor.getValue()).containsExactly(bytes);
        assertThat(fileNameCaptor.getValue())
                .endsWith(".png")
                .contains("avatar-card");

        ArgumentCaptor<TbMediaAsset> assetCaptor = ArgumentCaptor.forClass(TbMediaAsset.class);
        verify(mediaAssetMapper).insert(assetCaptor.capture());
        TbMediaAsset asset = assetCaptor.getValue();
        assertThat(asset.getWorkspaceId()).isEqualTo(100L);
        assertThat(asset.getSourceType()).isEqualTo("uploadedMaterialAsset");
        assertThat(asset.getFileName()).isEqualTo(fileNameCaptor.getValue());
        assertThat(asset.getSizeBytes()).isEqualTo((long) bytes.length);
        assertThat(asset.getStorageKind()).isEqualTo("object_storage");
        assertThat(asset.getWidth()).isEqualTo(3);
        assertThat(asset.getHeight()).isEqualTo(2);
        assertThat(result.getMaterialAssetId()).isEqualTo(6000L);
        assertThat(result.getPublicUrl()).isEqualTo(
                "http://localhost:19000/pip-studio/pipfile/100/material-asset-upload/2026/07/10/"
                        + fileNameCaptor.getValue()
        );
    }

    @Test
    void previewMaterialAssetReturnsCompletePublicUrl() {
        TbMediaAsset asset = new TbMediaAsset();
        asset.setId(5000L);
        asset.setWorkspaceId(100L);
        asset.setStatus("active");
        asset.setStorageKind("minio");
        asset.setStorageKey("pipfile/100/material/2026/07/10/image.png");
        String publicUrl = "http://localhost:19000/pip-studio/pipfile/100/material/2026/07/10/image.png";
        FilePreviewVO preview = FilePreviewVO.builder().fileUrl(publicUrl).build();

        when(mediaAssetMapper.selectOne(any())).thenReturn(asset);
        when(fileService.previewFile(context(), asset.getStorageKey())).thenReturn(preview);

        FilePreviewVO result = service().previewMaterialAsset(context(), 5000L);

        verify(fileService).previewFile(context(), asset.getStorageKey());
        assertThat(result.getFileUrl()).isEqualTo(publicUrl);
    }

    private JsonNode readJson(String value) {
        try {
            return OBJECT_MAPPER.readTree(value);
        } catch (Exception ex) {
            throw new AssertionError("Invalid JSON metadata", ex);
        }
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

    private MediaAssetService service() {
        return new MediaAssetService(mediaAssetMapper, mediaStorageService, fileService, objectStorageService);
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .activePlatformAccountId(200L)
                .operatorUserId(9L)
                .requestSource("test")
                .traceId("trace")
                .build();
    }
}
