package com.pip.studio.module.user.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.model.dto.UserProfileSnapshot;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 用户资料归一化服务，统一处理用户基础字段和偏好数组。
 */
@Service
public class UserProfileNormalizer {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 将数据库用户实体归一为应用会话所需的完整用户快照。
     *
     * @param user 用户实体
     * @return 归一化用户对象
     */
    public UserProfileSnapshot normalizeUserSnapshot(TbUser user) {
        return new UserProfileSnapshot(toJsonNode(normalizeUser(user)));
    }

    /**
     * 将数据库用户实体归一为内部 JSON 用户快照。
     *
     * @param user 用户实体
     * @return 归一化用户对象
     */
    ObjectNode normalizeUser(TbUser user) {
        if (user == null) {
            return null;
        }
        ObjectNode result = objectNode();
        result.put("id", user.getId());
        result.put("name", valueOrEmpty(user.getName()));
        result.put("username", valueOrEmpty(user.getName()));
        result.put("nickname", valueOrEmpty(user.getNickname()));
        result.put("wx_openid", valueOrEmpty(user.getWxOpenid()));
        result.put("role", blankDefault(user.getRole(), "user"));
        result.put("status", blankDefault(user.getStatus(), "active"));
        result.put("avatar_url", valueOrEmpty(user.getAvatarUrl()));
        result.put("phone", valueOrEmpty(user.getPhone()));
        result.put("email", valueOrEmpty(user.getEmail()));
        result.put("intro", valueOrEmpty(user.getIntro()));
        result.put("bio", valueOrEmpty(user.getIntro()));
        result.put("subscription_name", blankDefault(user.getSubscriptionName(), "基础版"));
        result.put("subscription_expires_at", valueOrEmpty(user.getSubscriptionExpiresAt()));
        result.put("wechat_open_id", valueOrEmpty(user.getWxOpenid()));
        result.put("wechat_name", valueOrEmpty(user.getWechatName()));
        result.put("qq_open_id", valueOrEmpty(user.getQqOpenid()));
        result.put("qq_name", valueOrEmpty(user.getQqName()));
        return result;
    }

    /**
     * 将归一化用户对象转换为应用 shell 需要的用户字段。
     *
     * @param user 归一化用户对象
     * @return 应用 shell 用户字段
     */
    ObjectNode serializeUserShell(ObjectNode user) {
        if (user == null) {
            return null;
        }
        ObjectNode result = objectNode();
        for (String key : new String[]{
                "id",
                "name",
                "username",
                "nickname",
                "role",
                "status",
                "avatar_url",
                "phone",
                "email",
                "intro",
                "bio",
                "subscription_name",
                "subscription_expires_at",
                "wechat_open_id",
                "wechat_name",
                "qq_open_id",
                "qq_name"
        }) {
            result.set(key, toJsonNode(user.get(key)));
        }
        return result;
    }

    /**
     * 解析 JSON 数组字符串，解析失败时返回空数组。
     *
     * @param text JSON 字符串
     * @return JSON 数组
     */
    ArrayNode parseArray(String text) {
        try {
            JsonNode array = OBJECT_MAPPER.readTree(blankDefault(text, "[]"));
            return arrayValue(array);
        } catch (Exception ignored) {
            return arrayNode();
        }
    }

    /**
     * 解析 JSON 文本数组，解析失败或不是数组时返回空列表。
     *
     * @param text JSON 数组字符串
     * @return 文本列表
     */
    List<String> parseTextArray(String text) {
        List<String> result = new ArrayList<>();
        try {
            JsonNode root = OBJECT_MAPPER.readTree(blankDefault(text, "[]"));
            if (root == null || !root.isArray()) {
                return result;
            }
            for (JsonNode item : root) {
                String value = item.isValueNode() ? item.asText() : item.toString();
                if (!value.isBlank()) {
                    result.add(value);
                }
            }
        } catch (Exception ignored) {
            return result;
        }
        return result;
    }

    /**
     * 将对象转为 JSON 字符串，用于数据库 JSON 文本字段存储。
     *
     * @param value 待序列化对象
     * @return JSON 字符串
     */
    String toJsonString(Object value) {
        try {
            return OBJECT_MAPPER.writeValueAsString(value == null ? objectNode() : value);
        } catch (Exception ignored) {
            return "{}";
        }
    }

    private JsonNode toJsonNode(Object value) {
        if (value == null) {
            return NullNode.getInstance();
        }
        if (value instanceof JsonNode node) {
            return node;
        }
        try {
            return OBJECT_MAPPER.valueToTree(value);
        } catch (Exception ignored) {
            return NullNode.getInstance();
        }
    }

    /**
     * 统一字符串 trim 规则。
     *
     * @param value 原始值
     * @return 去掉前后空白后的字符串
     */
    String text(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isNull() || node.isMissingNode()) {
                return "";
            }
            return (node.isValueNode() ? node.asText() : node.toString()).trim();
        }
        return value == null ? "" : String.valueOf(value).trim();
    }

    /**
     * 返回非空字符串，否则返回默认值。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 非空字符串
     */
    String blankDefault(Object value, String defaultValue) {
        String text = text(value);
        return text.isBlank() ? defaultValue : text;
    }

    /**
     * 返回非 null 字符串，否则返回空字符串。
     *
     * @param value 原始值
     * @return 字符串
     */
    String valueOrEmpty(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isNull() || node.isMissingNode()) {
                return "";
            }
            return node.isValueNode() ? node.asText() : node.toString();
        }
        return value == null ? "" : String.valueOf(value);
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    private ArrayNode arrayValue(JsonNode value) {
        return value instanceof ArrayNode array ? array : arrayNode();
    }

    /**
     * 图片模型服务商默认配置。
     *
     * @param baseUrl 默认 Base URL
     * @param model   默认模型
     */
}
