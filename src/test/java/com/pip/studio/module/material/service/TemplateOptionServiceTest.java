package com.pip.studio.module.material.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.module.material.entity.TbPersonaPreset;
import com.pip.studio.module.material.mapper.TbPersonaPresetMapper;
import com.pip.studio.module.material.model.dto.TemplateOptionDTO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TemplateOptionServiceTest {

    @Test
    void personaOptionsParsePresetProfileWithJacksonTree() {
        TbPersonaPresetMapper mapper = mock(TbPersonaPresetMapper.class);
        when(mapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(preset("""
                {
                  "description": "数据研究员——把复杂趋势讲清楚",
                  "voice_density": 0.9,
                  "uncertainty_rate": 0.1,
                  "opening_style": "news_hook",
                  "data_reaction_style": "evidence_chain",
                  "paragraph_max_length": 80,
                  "single_sentence_paragraph_rate": 0.12,
                  "closing_tendency": "implications",
                  "avoid": ["空话", "", "过度煽情", "标题党", "过长清单"]
                }
                """)));

        List<TemplateOptionDTO> options = newService(mapper).personaOptions();

        assertThat(options).hasSize(1);
        TemplateOptionDTO option = options.getFirst();
        assertThat(option.getName()).isEqualTo("data-researcher");
        assertThat(option.getLabel()).isEqualTo("数据研究员");
        assertThat(option.getDescription()).isEqualTo("数据研究员——把复杂趋势讲清楚");
        assertThat(option.getSummary()).isEqualTo("把复杂趋势讲清楚");
        assertThat(option.getVoiceLabel()).contains("个人在场感很强");
        assertThat(option.getBoundaryLabel()).contains("有边界感");
        assertThat(option.getOpeningLabel()).isEqualTo("常用行业事件、数字或新闻钩子直接起笔。");
        assertThat(option.getDataLabel()).isEqualTo("把数据当证据链，服务明确观点。");
        assertThat(option.getRhythmLabel()).contains("关键处会用短句切一下");
        assertThat(option.getClosingLabel()).contains("接下来意味着什么");
        assertThat(option.getAvoid()).containsExactly("空话", "过度煽情", "标题党", "过长清单");
    }

    @Test
    void personaOptionsFallbackToPresetDescriptionWhenProfileJsonIsInvalid() {
        TbPersonaPresetMapper mapper = mock(TbPersonaPresetMapper.class);
        when(mapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(preset("not-json")));

        TemplateOptionDTO option = newService(mapper).personaOptions().getFirst();

        assertThat(option.getDescription()).isEqualTo("数据库描述");
        assertThat(option.getSummary()).isEqualTo("数据库描述");
        assertThat(option.getVoiceLabel()).isEqualTo("默认按内容自然浮现作者存在感。");
        assertThat(option.getAvoid()).isEmpty();
    }

    private static TbPersonaPreset preset(String profileJson) {
        TbPersonaPreset preset = new TbPersonaPreset();
        preset.setName(" data-researcher ");
        preset.setLabel(" 数据研究员 ");
        preset.setDescription("数据库描述");
        preset.setProfileJson(profileJson);
        return preset;
    }

    private static TemplateOptionService newService(TbPersonaPresetMapper mapper) {
        return new TemplateOptionService(mapper, mock(TemplateAssetResourceService.class));
    }
}
