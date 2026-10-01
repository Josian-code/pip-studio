package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.CreativeSourceInputDTO;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.material.service.MaterialCreationReferenceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Objects;

/** 来源引用的草稿阶段校验，不替代读取器、来源快照或临时发散采用事务。 */
@Service
@RequiredArgsConstructor
public class CreativeSourceReferenceService {
    /** 单个 Brief 来源上限，与表单契约保持一致。 */
    private static final int MAX_SOURCES = 20;
    /** URI 端口号的协议上限；不是出网白名单。 */
    private static final int MAX_PORT = 65535;
    private final Validator validator;
    private final OriginalContentFetchService inspirationService;
    private final MaterialCreationReferenceService materialService;
    private final LegacyContentMigrationService legacyMigrationService;

    /**
     * 规范化有序来源，拒绝串用类型字段；URL 仅检查语法，不做出网判断。
     *
     * @param sources 最多 20 条来源，可空
     * @return 有序规范化引用，不读取数据库或外部资料
     */
    public List<CreativeSourceInputDTO> normalize(List<CreativeSourceInputDTO> sources) {
        if (sources == null) {
            return List.of();
        }
        if (sources.size() > MAX_SOURCES) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        return sources.stream().map(this::normalizeSource).toList();
    }

    /**
     * 经来源 Owner 校验当前引用权限，不接受客户端证明；文本和链接不执行外部读取。
     *
     * @param context 明确空间和操作者
     * @param sources 已完成结构校验的来源
     */
    public void validateReferences(WorkspaceRequestContext context, List<CreativeSourceInputDTO> sources) {
        for (var source : sources) {
            switch (source.kind()) {
                case INSPIRATION -> inspirationService.creationReference(context, source.hotspotItemId(), source.channelItemId());
                case MATERIAL -> {
                    if (source.materialAssetId() != null) {
                        materialService.reference(context, source.materialAssetId());
                    } else {
                        materialService.requireUploadKey(context, source.materialStorageKey());
                    }
                }
                case LINK, TEXT -> { }
                case LEGACY_CONTENT -> {
                    var legacy = source.legacyContent();
                    var reviewed = legacyMigrationService.preview(context, legacy.contentItemId(), legacy.bodyId());
                    if (!Objects.equals(reviewed.sourceHash(), legacy.sourceHash())) {
                        throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
                    }
                }
            }
        }
    }

    private CreativeSourceInputDTO normalizeSource(CreativeSourceInputDTO source) {
        if (source == null || !validator.validate(source).isEmpty()) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        String url = optional(source.url());
        String text = optional(source.text());
        String storageKey = optional(source.materialStorageKey());
        String adoptionRequestId = source.adoptionRequestId();
        var legacy = source.legacyContent();
        boolean valid = switch (source.kind()) {
            case INSPIRATION -> (source.hotspotItemId() != null || source.channelItemId() != null)
                    && source.materialAssetId() == null && storageKey == null
                    && url == null && text == null && legacy == null;
            case MATERIAL -> (source.materialAssetId() != null ^ storageKey != null)
                    && source.channelItemId() == null && source.hotspotItemId() == null
                    && url == null && text == null && adoptionRequestId == null && legacy == null;
            case LINK -> url != null && source.channelItemId() == null && source.hotspotItemId() == null
                    && source.materialAssetId() == null && storageKey == null && text == null && adoptionRequestId == null
                    && legacy == null;
            case TEXT -> text != null && source.channelItemId() == null && source.hotspotItemId() == null
                    && source.materialAssetId() == null && storageKey == null && url == null && adoptionRequestId == null
                    && legacy == null;
            case LEGACY_CONTENT -> legacy != null && source.channelItemId() == null && source.hotspotItemId() == null
                    && source.materialAssetId() == null && storageKey == null && url == null && text == null
                    && adoptionRequestId == null;
        };
        if (!valid || source.role() != null
                && source.kind() != com.pip.studio.common.enums.CreationSourceKindEnum.MATERIAL
                && source.kind() != com.pip.studio.common.enums.CreationSourceKindEnum.TEXT) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        if (url != null) {
            validateUrl(url);
        }
        return new CreativeSourceInputDTO(source.kind(), source.hotspotItemId(), source.channelItemId(),
                source.materialAssetId(), url, text, optional(source.label()), optional(source.direction()), storageKey,
                adoptionRequestId, legacy, source.role());
    }

    // 这里只保存引用；后续出网必须另外核验 DNS/IP、每次重定向和响应限额。
    private void validateUrl(String value) {
        try {
            URI uri = new URI(value);
            if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getUserInfo() != null || uri.getPort() == 0 || uri.getPort() > MAX_PORT) {
                throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
            }
        } catch (URISyntaxException exception) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
    }

    private String optional(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
