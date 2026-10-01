package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationSourceKindEnum;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.enums.CreativeSourceWarningEnum;
import com.pip.studio.module.content.entity.TbContentSourceSnapshot;
import com.pip.studio.module.content.mapper.TbContentSourceSnapshotMapper;
import com.pip.studio.module.content.model.dto.CreativeSourceInputDTO;
import com.pip.studio.module.content.model.dto.LegacyContentSnapshotDTO;
import com.pip.studio.module.content.model.dto.LegacyContentSourceDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/** 版本化来源读回资产；固定旧字节不是生产库存量对账的替代物。 */
@ExtendWith(MockitoExtension.class)
class CreativeLegacySourceReaderCompatibilityTest {
    private static final List<String> OLD_SNAPSHOT_HASHES = List.of(
            "c049d6720e9875597cd0990bc493274870dcb374492cb9aaffcf2f28f79850a8",
            "d049639f8e2f53e2a5e0afc1d3abaccdec6b1e9e8d8c0654813ca99732083331");
    @Mock private LegacyContentMigrationService legacy;
    @Mock private TbContentSourceSnapshotMapper snapshots;
    @Mock private WorkspaceService workspaces;
    @Mock private CreativeSourceReferenceService references;
    @Mock private CreativeSourceFactService factService;
    @Mock private Validator validator;
    @Spy private ObjectMapper mapper = new ObjectMapper();
    @InjectMocks private CreativeSourceReaderService reader;
    @InjectMocks private CreativeSourceSnapshotService sourceService;

    @Test
    void oldV1BodyOneAndTwoReadWithoutNewNullableFieldsOrChangedHash() throws IOException {
        var context = context();
        for (int version : List.of(1, 2)) {
            String original = fixture("source-reader-v1-body" + version + ".json");
            String expectedHash = OLD_SNAPSHOT_HASHES.get(version - 1);
            assertThat(DigestUtil.sha256Hex(original)).isEqualTo(expectedHash);
            var row = new TbContentSourceSnapshot();
            row.setId(700L + version);
            row.setWorkspaceId(context.getWorkspaceId());
            row.setBriefId(31L);
            row.setBriefVersion(1L);
            row.setJobId(40L);
            row.setSnapshotJson(original);
            row.setSnapshotHash(expectedHash);
            row.setSourceInputHash("ba8bc4252b65f84a8f541223cc814e2e866d1adc36b7a7f816ff3d5579e0e241");
            row.setReaderVersion(CreativeSourceReaderService.READER_VERSION);
            when(snapshots.selectOne(any(Wrapper.class))).thenReturn(row);
            when(factService.analyze(any())).thenReturn(new CreativeSourceFactService.Analysis(List.of(), List.of()));
            var result = sourceService.detail(context, row.getId());
            assertThat(result.readerVersion()).isEqualTo("creation-source-reader-v1");
            assertThat(result.snapshotHash()).isEqualTo(expectedHash);
            assertThat(result.sources()).isEmpty();
            assertThat(original).doesNotContain("legacyContent", "adoptedDirection");
        }
    }

    @Test
    void actualV2ReaderCanReadAnOldArticleAndOrdinaryTextWithoutChangingTheTargetForm() {
        var context = context();
        var source = new CreativeSourceInputDTO(CreationSourceKindEnum.LEGACY_CONTENT,
                null, null, null, null, null, null, null, null, null,
                new LegacyContentSourceDTO(51L, 52L, "a".repeat(64)));
        when(legacy.preview(context, 51L, 52L)).thenReturn(new LegacyContentSnapshotDTO(
                11L, 51L, 52L, 1, CreationContentTypeEnum.ARTICLE, "html", "a".repeat(64),
                "原稿", "", "", "<p>旧正文</p>", "", "[]", List.of(), "{}", "<p>旧正文</p>", null));
        var evidence = reader.read(context, source, 0, CreativeSourceReaderService.LEGACY_READER_VERSION);
        assertThat(evidence.readableScope()).isEqualTo(CreativeSourceScopeEnum.EXTRACTED_TEXT);
        assertThat(evidence.fragments().getFirst().text()).contains("旧正文");
        assertThat(evidence.warnings()).contains(CreativeSourceWarningEnum.RIGHTS_UNVERIFIED);
        var text = new CreativeSourceInputDTO(CreationSourceKindEnum.TEXT, null, null, null, null,
                "本次补充文字", null, null, null, null);
        assertThat(reader.read(context, text, 1, CreativeSourceReaderService.LEGACY_READER_VERSION).fragments().getFirst().text())
                .isEqualTo("本次补充文字");
        assertThatThrownBy(() -> reader.read(context, source, 0, CreativeSourceReaderService.READER_VERSION))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void changedLegacyHashAndImageWithoutReadableTextNeverPretendToUnderstandPixels() {
        var context = context();
        var source = new CreativeSourceInputDTO(CreationSourceKindEnum.LEGACY_CONTENT,
                null, null, null, null, null, null, null, null, null,
                new LegacyContentSourceDTO(61L, 62L, "a".repeat(64)));
        when(legacy.preview(context, 61L, 62L)).thenReturn(new LegacyContentSnapshotDTO(
                11L, 61L, 62L, 1, CreationContentTypeEnum.IMAGE, "gallery", "b".repeat(64),
                "", "", "", "", "", "[]", List.of(), "{}", "", null));
        assertThatThrownBy(() -> reader.read(context, source, 0, CreativeSourceReaderService.LEGACY_READER_VERSION))
                .isInstanceOf(RuntimeException.class);
        when(legacy.preview(context, 61L, 62L)).thenReturn(new LegacyContentSnapshotDTO(
                11L, 61L, 62L, 1, CreationContentTypeEnum.IMAGE, "gallery", "a".repeat(64),
                "", "", "", "", "", "[]", List.of(), "{}", "", null));
        var result = reader.read(context, source, 0, CreativeSourceReaderService.LEGACY_READER_VERSION);
        assertThat(result.readableScope()).isEqualTo(CreativeSourceScopeEnum.UNAVAILABLE);
        assertThat(result.warnings()).contains(CreativeSourceWarningEnum.VISUAL_NOT_INTERPRETED);
        assertThat(result.fragments()).isEmpty();
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(7L).build();
    }

    private String fixture(String name) throws IOException {
        try (var input = getClass().getResourceAsStream("/creation-fixtures/" + name)) {
            assertThat(input).isNotNull();
            return new String(input.readAllBytes(), StandardCharsets.UTF_8).stripTrailing();
        }
    }
}
