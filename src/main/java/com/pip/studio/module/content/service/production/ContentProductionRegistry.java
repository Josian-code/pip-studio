package com.pip.studio.module.content.service.production;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentProductionDescriptorDTO;
import com.pip.studio.module.content.model.dto.ContentProductionRefDTO;
import com.pip.studio.module.content.model.dto.CreativeFrozenInputDTO;
import org.springframework.stereotype.Component;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 精确生产契约注册；无 latest 兜底，历史映射集中于一个入口。 */
@Component
public class ContentProductionRegistry {
    private final Map<ContentProductionRefDTO, ContentProductionStrategy> versions;
    private final Map<Key, ContentProductionStrategy> preparation;
    private final Map<CreationContentTypeEnum, String> defaults;

    public ContentProductionRegistry(List<ContentProductionStrategy> strategies) {
        var refs = new HashMap<ContentProductionRefDTO, ContentProductionStrategy>();
        var keys = new HashMap<Key, ContentProductionStrategy>();
        var defaultKeys = new HashMap<CreationContentTypeEnum, String>();
        for (var strategy : strategies) {
            var d = strategy.descriptor();
            if (d == null || d.producerKey() == null || !d.producerKey().matches("[a-z][a-z0-9_.-]{0,63}")
                    || d.contractVersion() <= 0 || d.contentType() == null || d.modelRole() == null
                    || !d.presentationSubtypes().contains(d.defaultSubtype()) || strategy.supportedJobTypes().isEmpty()
                    || refs.putIfAbsent(d.ref(), strategy) != null) {
                throw new IllegalStateException("Duplicate or invalid production declaration");
            }
            if (!strategy.canPrepareNewInputs()) continue;
            if (defaultKeys.putIfAbsent(d.contentType(), d.defaultSubtype()) != null) {
                throw new IllegalStateException("Duplicate production type default");
            }
            for (var subtype : d.presentationSubtypes()) {
                if (subtype == null || subtype.isBlank() || keys.putIfAbsent(new Key(d.contentType(), subtype), strategy) != null) {
                    throw new IllegalStateException("Duplicate or invalid production preparation key");
                }
            }
        }
        versions = Map.copyOf(refs);
        preparation = Map.copyOf(keys);
        defaults = Map.copyOf(defaultKeys);
    }

    /** 用于新输入选择，只将空子型解释为该类型声明的默认值。 */
    public ContentProductionStrategy prepareFor(CreationContentTypeEnum type, String subtype) {
        var strategy = preparation.get(new Key(type, subtype == null ? defaults.get(type) : subtype));
        if (strategy == null) throw unavailable(type);
        return strategy;
    }

    /** 先由版本 Owner 核对原 raw Hash，再按明确历史映射或新精确 ref 读取。 */
    public ContentProductionStrategy resolveFrozen(CreativeFrozenInputDTO input) {
        if (input == null || input.input() == null || input.input().contentType() == null) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_INVALID);
        }
        if (input.input().contentType() == CreationContentTypeEnum.VIDEO
                || input.input().contentType() == CreationContentTypeEnum.AUDIO) {
            throw new BusinessException(Code.CONTENT_TYPE_UNAVAILABLE);
        }
        ContentProductionRefDTO ref;
        if (input.schemaVersion() == 1 && input.productionRef() == null) {
            ref = switch (input.input().contentType()) {
                case ARTICLE -> new ContentProductionRefDTO("neutral_article", 1);
                case IMAGE -> new ContentProductionRefDTO("neutral_image", 1);
                default -> throw new BusinessException(Code.CONTENT_TYPE_UNAVAILABLE);
            };
        } else if ((input.schemaVersion() == 2 || input.schemaVersion() == 3) && input.productionRef() != null) {
            ref = input.productionRef();
        } else throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_INVALID);
        var strategy = versions.get(ref);
        if (strategy == null) throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_INVALID);
        var d = strategy.descriptor();
        String subtype = input.input().presentationSubtype();
        if (d.contentType() != input.input().contentType()
                || subtype != null && !d.presentationSubtypes().contains(subtype)
                || input.platform() != null && input.platform().presentationSubtype() != null
                    && !d.presentationSubtypes().contains(input.platform().presentationSubtype())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_INVALID);
        }
        return strategy;
    }

    /** 真实代码能力，不检查权限、模型连接或价格。 */
    public Optional<ContentProductionDescriptorDTO> descriptor(CreationContentTypeEnum type) {
        String subtype = defaults.get(type);
        return Optional.ofNullable(preparation.get(new Key(type, subtype))).map(ContentProductionStrategy::descriptor);
    }

    /** Worker 领取范围只来自已注册实现，不注册未实现的视频音频。 */
    public List<String> jobTypes() {
        return versions.values().stream().flatMap(strategy -> strategy.supportedJobTypes().stream()).distinct().sorted().toList();
    }

    private BusinessException unavailable(CreationContentTypeEnum type) {
        if (type == CreationContentTypeEnum.VIDEO || type == CreationContentTypeEnum.AUDIO) {
            return new BusinessException(Code.CONTENT_TYPE_UNAVAILABLE);
        }
        return new BusinessException(Code.CREATIVE_GENERATION_UNSUPPORTED);
    }

    private record Key(CreationContentTypeEnum type, String subtype) { }
}
