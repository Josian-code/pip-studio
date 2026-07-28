package com.pip.studio.module.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.entity.TbSystemSetting;
import com.pip.studio.module.admin.mapper.TbSystemSettingMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SystemSettingServiceTest {

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        if (TableInfoHelper.getTableInfo(TbSystemSetting.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbSystemSetting.class);
        }
    }

    @Mock
    private TbSystemSettingMapper systemSettingMapper;

    @Test
    void getStringListParsesTypedTextArrayWithJacksonBoundary() {
        when(systemSettingMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(setting(
                "[\"增长\", \"\", 3, {\"source\":\"system\"}, null]"
        ));

        List<String> result = service().getStringList("dashboard.dismissed", List.of("fallback"));

        assertThat(result).containsExactly("增长", "3", "{\"source\":\"system\"}");
    }

    @Test
    void getStringListFallsBackOnlyWhenArrayIsMissingInvalidOrEmpty() {
        List<String> fallback = List.of("fallback");
        when(systemSettingMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(
                null,
                setting("not-json"),
                setting("{\"value\":1}"),
                setting("[]"),
                setting("[\"\"]")
        );

        assertThat(service().getStringList("missing", fallback)).containsExactly("fallback");
        assertThat(service().getStringList("invalid", fallback)).containsExactly("fallback");
        assertThat(service().getStringList("object", fallback)).containsExactly("fallback");
        assertThat(service().getStringList("empty", fallback)).containsExactly("fallback");
        assertThat(service().getStringList("blank-item", fallback)).isEmpty();
    }

    @Test
    void saveStringListWritesFilteredJsonArrayWithoutFastjsonArrayBoundary() {
        when(systemSettingMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);

        service().saveStringList(" dashboard.dismissed ", List.of(" alert-1 ", "", "alert-2"));

        ArgumentCaptor<TbSystemSetting> settingCaptor = ArgumentCaptor.forClass(TbSystemSetting.class);
        verify(systemSettingMapper).insert(settingCaptor.capture());
        assertThat(settingCaptor.getValue().getSettingKey()).isEqualTo("dashboard.dismissed");
        assertThat(settingCaptor.getValue().getValueJson()).isEqualTo("[\"alert-1\",\"alert-2\"]");
    }

    @Test
    void saveStringListUpdatesExistingSetting() {
        TbSystemSetting existing = setting("[\"old\"]");
        existing.setId(19L);
        when(systemSettingMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(existing);

        service().saveStringList("dashboard.dismissed", List.of("new"));

        verify(systemSettingMapper).update(any(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void getWebConfigReturnsEmptyObjectWhenSettingDoesNotExist() {
        when(systemSettingMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);

        assertThat(service().getWebConfig().getId()).isNull();
        assertThat(service().getWebConfig().getConfig()).isEqualTo("{}");
    }

    @Test
    void saveWebConfigValidatesAndNormalizesJsonObject() {
        when(systemSettingMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);

        service().saveWebConfig(" { \"theme\": \"neutral\" } ");

        ArgumentCaptor<TbSystemSetting> settingCaptor = ArgumentCaptor.forClass(TbSystemSetting.class);
        verify(systemSettingMapper).insert(settingCaptor.capture());
        assertThat(settingCaptor.getValue().getSettingKey()).isEqualTo("web.config");
        assertThat(settingCaptor.getValue().getValueJson()).isEqualTo("{\"theme\":\"neutral\"}");
    }

    @Test
    void saveWebConfigRejectsNonObjectJson() {
        assertThatThrownBy(() -> service().saveWebConfig("[1,2,3]"))
                .isInstanceOf(BusinessException.class);
    }

    private SystemSettingService service() {
        return new SystemSettingService(systemSettingMapper, new ObjectMapper());
    }

    private static TbSystemSetting setting(String valueJson) {
        TbSystemSetting setting = new TbSystemSetting();
        setting.setSettingKey("dashboard.dismissed");
        setting.setValueJson(valueJson);
        return setting;
    }
}
