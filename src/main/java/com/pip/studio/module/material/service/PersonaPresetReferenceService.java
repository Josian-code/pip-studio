package com.pip.studio.module.material.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.module.material.entity.TbPersonaPreset;
import com.pip.studio.module.material.mapper.TbPersonaPresetMapper;
import com.pip.studio.module.material.model.dto.PersonaPresetProfileDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 写作人格预设跨模块引用查询服务。
 */
@Service
@RequiredArgsConstructor
public class PersonaPresetReferenceService {

    private final TbPersonaPresetMapper personaPresetMapper;

    /**
     * 按名称、标签或展示选项名称查询启用中的写作人格预设。
     *
     * @param personaName 人格名称、标签或展示名称
     * @return 人格预设快照，未命中时返回 null
     */
    public PersonaPresetProfileDTO findEnabledProfile(String personaName) {
        String target = text(personaName).toLowerCase();
        if (target.isBlank()) {
            return null;
        }
        List<TbPersonaPreset> presets = personaPresetMapper.selectList(new LambdaQueryWrapper<TbPersonaPreset>()
                .eq(TbPersonaPreset::getEnabled, true)
                .orderByAsc(TbPersonaPreset::getSortOrder)
                .orderByAsc(TbPersonaPreset::getId));
        for (TbPersonaPreset preset : presets) {
            String name = text(preset.getName());
            String label = text(preset.getLabel());
            String description = text(preset.getDescription());
            String optionLabel = personaOptionLabel(name, description);
            if (!List.of(name.toLowerCase(), label.toLowerCase(), optionLabel.toLowerCase()).contains(target)) {
                continue;
            }
            return new PersonaPresetProfileDTO(name, label, description, text(preset.getProfileJson()));
        }
        return null;
    }

    private String personaOptionLabel(String name, String description) {
        String cleanDescription = text(description);
        if (!cleanDescription.isBlank()) {
            return cleanDescription;
        }
        return text(name);
    }

    private String text(String value) {
        return value == null ? "" : value.trim();
    }
}
