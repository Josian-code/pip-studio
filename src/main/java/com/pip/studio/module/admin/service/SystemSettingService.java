package com.pip.studio.module.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.entity.TbSystemSetting;
import com.pip.studio.module.admin.mapper.TbSystemSettingMapper;
import com.pip.studio.module.admin.model.vo.SystemConfigVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.pip.studio.common.util.TextValues.blankDefault;

/**
 * 系统配置服务，负责 JSON 配置的读取和写入。
 */
@Service
@RequiredArgsConstructor
public class SystemSettingService {

    /**
     * 前端通用界面配置键。
     */
    private static final String WEB_CONFIG_KEY = "web.config";
    /**
     * 空 JSON 对象。
     */
    private static final String EMPTY_CONFIG_JSON = "{}";

    private final TbSystemSettingMapper systemSettingMapper;
    private final ObjectMapper objectMapper;

    /**
     * 读取原始 JSON 配置文本。
     *
     * @param key 配置键
     * @return 原始配置 JSON；不存在时返回空字符串
     */
    public String getValueJson(String key) {
        TbSystemSetting setting = getSetting(key);
        return setting == null ? "" : valueOrEmpty(setting.getValueJson());
    }

    /**
     * 读取字符串列表配置。
     *
     * @param key          配置键
     * @param defaultValue 默认值
     * @return 字符串列表
     */
    public List<String> getStringList(String key, List<String> defaultValue) {
        TbSystemSetting setting = getSetting(key);
        if (setting == null) {
            return defaultValue == null ? List.of() : new ArrayList<>(defaultValue);
        }
        TextArrayParseResult parsed = parseTextArray(setting.getValueJson());
        if (!parsed.hasItems() && defaultValue != null) {
            return new ArrayList<>(defaultValue);
        }
        return parsed.values();
    }

    /**
     * 保存字符串列表配置。
     *
     * @param key    配置键
     * @param values 字符串列表
     */
    @Transactional(rollbackFor = Exception.class)
    public void saveStringList(String key, List<String> values) {
        ArrayNode stored = objectMapper.createArrayNode();
        if (values != null) {
            for (String value : values) {
                String text = text(value);
                if (!text.isBlank()) {
                    stored.add(text);
                }
            }
        }
        saveValue(key, stored);
    }

    /**
     * 保存 JSON 配置文本。
     *
     * @param key       配置键
     * @param valueJson JSON 配置文本
     */
    @Transactional(rollbackFor = Exception.class)
    public void saveValueJson(String key, String valueJson) {
        saveCleanValueJson(key, blankDefault(valueJson, "{}"));
    }

    /**
     * 获取前端通用界面配置。
     *
     * @return 配置 ID 和 JSON 内容；未配置时返回空 JSON 对象
     */
    public SystemConfigVO getWebConfig() {
        TbSystemSetting setting = getSetting(WEB_CONFIG_KEY);
        return SystemConfigVO.builder()
                .id(setting == null ? null : setting.getId())
                .config(setting == null ? EMPTY_CONFIG_JSON : blankDefault(setting.getValueJson(), EMPTY_CONFIG_JSON))
                .build();
    }

    /**
     * 保存前端通用界面配置。
     *
     * @param config JSON 对象配置
     */
    @Transactional(rollbackFor = Exception.class)
    public void saveWebConfig(String config) {
        saveCleanValueJson(WEB_CONFIG_KEY, validObjectJson(config));
    }

    /**
     * 保存内部配置值。
     *
     * @param key   配置键
     * @param value 配置值
     */
    private void saveValue(String key, JsonNode value) {
        saveCleanValueJson(key, toJsonString(value));
    }

    private void saveCleanValueJson(String key, String valueJson) {
        String cleanKey = text(key);
        if (cleanKey.isBlank()) {
            return;
        }
        TbSystemSetting existing = getSetting(cleanKey);
        if (existing == null) {
            TbSystemSetting setting = new TbSystemSetting();
            setting.setSettingKey(cleanKey);
            setting.setValueJson(valueJson);
            systemSettingMapper.insert(setting);
            return;
        }
        systemSettingMapper.update(null, new LambdaUpdateWrapper<TbSystemSetting>()
                .eq(TbSystemSetting::getId, existing.getId())
                .set(TbSystemSetting::getValueJson, valueJson)
                .set(TbSystemSetting::getUpdateTime, LocalDateTime.now()));
    }

    /**
     * 按配置键查询配置实体。
     *
     * @param key 配置键
     * @return 配置实体
     */
    private TbSystemSetting getSetting(String key) {
        String cleanKey = text(key);
        if (cleanKey.isBlank()) {
            return null;
        }
        return systemSettingMapper.selectOne(new LambdaQueryWrapper<TbSystemSetting>()
                .eq(TbSystemSetting::getSettingKey, cleanKey)
                .last("limit 1"));
    }

    private TextArrayParseResult parseTextArray(String value) {
        List<String> result = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(blankDefault(value, "[]"));
            if (root == null || !root.isArray()) {
                return TextArrayParseResult.empty();
            }
            for (JsonNode item : root) {
                String itemText = jsonText(item);
                if (!itemText.isBlank()) {
                    result.add(itemText);
                }
            }
            return new TextArrayParseResult(root.size() > 0, result);
        } catch (Exception ignored) {
            return TextArrayParseResult.empty();
        }
    }

    private String toJsonString(JsonNode value) {
        return value == null ? "{}" : value.toString();
    }

    private String validObjectJson(String value) {
        try {
            JsonNode root = objectMapper.readTree(blankDefault(value, EMPTY_CONFIG_JSON));
            if (root == null || !root.isObject()) {
                throw new BusinessException(Code.SYSTEM_CONFIG_INVALID);
            }
            return root.toString();
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.SYSTEM_CONFIG_INVALID, ex);
        }
    }

    private String jsonText(JsonNode value) {
        if (value == null || value.isNull()) {
            return "";
        }
        return text(value.isValueNode() ? value.asText() : value.toString());
    }

    private String text(String value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private String valueOrEmpty(String value) {
        return value == null ? "" : String.valueOf(value);
    }

    private record TextArrayParseResult(boolean hasItems, List<String> values) {

        private static TextArrayParseResult empty() {
            return new TextArrayParseResult(false, List.of());
        }
    }
}
