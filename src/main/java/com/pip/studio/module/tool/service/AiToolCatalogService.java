package com.pip.studio.module.tool.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.ClassPathTextResources;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.tool.entity.TbAiToolItemScene;
import com.pip.studio.module.tool.entity.TbAiToolMenu;
import com.pip.studio.module.tool.entity.TbAiToolItem;
import com.pip.studio.module.tool.entity.TbAiToolScene;
import com.pip.studio.module.tool.entity.TbAiToolSceneMenu;
import com.pip.studio.module.tool.mapper.TbAiToolItemSceneMapper;
import com.pip.studio.module.tool.mapper.TbAiToolItemMapper;
import com.pip.studio.module.tool.mapper.TbAiToolMenuMapper;
import com.pip.studio.module.tool.mapper.TbAiToolSceneMapper;
import com.pip.studio.module.tool.mapper.TbAiToolSceneMenuMapper;
import com.pip.studio.module.tool.model.vo.AiToolCatalogVO;
import com.pip.studio.module.tool.model.vo.AiToolCategoryVO;
import com.pip.studio.module.tool.model.vo.AiToolItemVO;
import com.pip.studio.module.tool.model.vo.AiToolMenuItemVO;
import com.pip.studio.module.tool.model.vo.AiToolMenuSectionVO;
import com.pip.studio.module.tool.model.vo.AiToolRouteMetaVO;
import com.pip.studio.module.tool.model.vo.AiToolSceneVO;
import com.pip.studio.module.tool.model.vo.AiToolTagVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * AI 工具目录服务，负责给前端工作台提供后端驱动的工具分类、菜单和卡片数据。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiToolCatalogService {

    /**
     * AI 工具目录 classpath 资源路径。
     */
    private static final String CATALOG_RESOURCE_PATH = "tool/ai-tools-catalog.json";
    /**
     * AI 工具页前端路由。
     */
    private static final String AI_TOOLS_PATH = "/ai-tools";
    /**
     * 外部工具来源值。
     */
    private static final String SOURCE_EXTERNAL = "external";
    /**
     * 站内工具来源值。
     */
    private static final String SOURCE_INTERNAL = "internal";
    /**
     * 全部分类 Key。
     */
    private static final String CATEGORY_ALL = "all";
    /**
     * 工具列表视图。
     */
    private static final String VIEW_TOOLS = "tools";
    /**
     * 收藏视图。
     */
    private static final String VIEW_FAVORITES = "favorites";
    /**
     * 收藏菜单图标 Key。
     */
    private static final String ICON_STAR = "Star";
    /**
     * 生效状态值。
     */
    private static final String STATUS_ACTIVE = "active";
    /**
     * 审核通过状态值。
     */
    private static final String REVIEW_APPROVED = "approved";
    /**
     * 外部工具默认按钮文案。
     */
    private static final String EXTERNAL_ACTION_LABEL = "访问官网";
    /**
     * 站内工具默认按钮文案。
     */
    private static final String INTERNAL_ACTION_LABEL = "开始使用";
    /**
     * 最近使用区域默认展示数量。
     */
    private static final int RECENT_TOOL_LIMIT = 8;

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final TbAiToolMenuMapper aiToolMenuMapper;
    private final TbAiToolSceneMapper aiToolSceneMapper;
    private final TbAiToolItemMapper aiToolItemMapper;
    private final TbAiToolSceneMenuMapper aiToolSceneMenuMapper;
    private final TbAiToolItemSceneMapper aiToolItemSceneMapper;

    private volatile AiToolCatalogVO cachedResourceCatalog;

    /**
     * 查询 AI 工具目录。
     *
     * @return AI 工具分类、场景、菜单和工具卡片目录
     */
    public AiToolCatalogVO getCatalog() {
        return loadCatalog();
    }

    private AiToolCatalogVO loadCatalog() {
        try {
            AiToolCatalogVO databaseCatalog = loadDatabaseCatalog();
            if (!databaseCatalog.getTools().isEmpty()) {
                return databaseCatalog;
            }
        } catch (RuntimeException ex) {
            log.warn("AI 工具目录数据库读取失败，降级使用 classpath 目录。", ex);
        }
        return loadResourceCatalog();
    }

    private AiToolCatalogVO loadDatabaseCatalog() {
        List<TbAiToolMenu> menuRows = aiToolMenuMapper.selectList(Wrappers.<TbAiToolMenu>lambdaQuery()
                .eq(TbAiToolMenu::getStatus, STATUS_ACTIVE)
                .orderByAsc(TbAiToolMenu::getSource)
                .orderByAsc(TbAiToolMenu::getSortOrder)
                .orderByAsc(TbAiToolMenu::getId));
        List<TbAiToolScene> sceneRows = aiToolSceneMapper.selectList(Wrappers.<TbAiToolScene>lambdaQuery()
                .eq(TbAiToolScene::getStatus, STATUS_ACTIVE)
                .orderByAsc(TbAiToolScene::getSource)
                .orderByAsc(TbAiToolScene::getSortOrder)
                .orderByAsc(TbAiToolScene::getId));
        List<TbAiToolSceneMenu> sceneMenuRows = aiToolSceneMenuMapper.selectList(Wrappers.<TbAiToolSceneMenu>lambdaQuery()
                .eq(TbAiToolSceneMenu::getStatus, STATUS_ACTIVE)
                .orderByAsc(TbAiToolSceneMenu::getSource)
                .orderByAsc(TbAiToolSceneMenu::getMenuKey)
                .orderByDesc(TbAiToolSceneMenu::getPrimaryMount)
                .orderByAsc(TbAiToolSceneMenu::getSortOrder)
                .orderByAsc(TbAiToolSceneMenu::getId));
        List<TbAiToolItem> toolRows = aiToolItemMapper.selectList(Wrappers.<TbAiToolItem>lambdaQuery()
                .eq(TbAiToolItem::getStatus, STATUS_ACTIVE)
                .orderByAsc(TbAiToolItem::getSource)
                .orderByAsc(TbAiToolItem::getPrimaryMenuKey)
                .orderByAsc(TbAiToolItem::getPrimarySceneKey)
                .orderByAsc(TbAiToolItem::getSortOrder)
                .orderByAsc(TbAiToolItem::getId));
        List<TbAiToolItemScene> itemSceneRows = aiToolItemSceneMapper.selectList(Wrappers.<TbAiToolItemScene>lambdaQuery()
                .eq(TbAiToolItemScene::getStatus, STATUS_ACTIVE)
                .orderByAsc(TbAiToolItemScene::getSource)
                .orderByAsc(TbAiToolItemScene::getToolId)
                .orderByDesc(TbAiToolItemScene::getPrimaryMount)
                .orderByAsc(TbAiToolItemScene::getSortOrder)
                .orderByAsc(TbAiToolItemScene::getId));

        Map<String, List<String>> menuKeysByScene = buildMenuKeysByScene(sceneMenuRows);
        Map<String, List<String>> sceneKeysByTool = buildSceneKeysByTool(itemSceneRows);
        Map<String, List<String>> menuKeysByTool = buildMenuKeysByTool(itemSceneRows, menuKeysByScene);
        List<AiToolCategoryVO> categories = toCategories(menuRows);
        List<AiToolSceneVO> scenes = toScenes(sceneRows, menuKeysByScene);
        List<AiToolItemVO> tools = toToolItems(toolRows, sceneKeysByTool, menuKeysByTool);

        return AiToolCatalogVO.builder()
                .categories(categories)
                .scenes(scenes)
                .menuSections(buildMenuSections(categories))
                .routeMeta(buildRouteMeta(categories))
                .tools(tools)
                .recentToolIds(buildRecentToolIds(tools))
                .build();
    }

    private AiToolCatalogVO loadResourceCatalog() {
        AiToolCatalogVO current = cachedResourceCatalog;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (cachedResourceCatalog == null) {
                cachedResourceCatalog = loadResourceCatalogFromClasspath();
            }
            return cachedResourceCatalog;
        }
    }

    private AiToolCatalogVO loadResourceCatalogFromClasspath() {
        JsonNode root = readCatalogRoot();
        List<AiToolCategoryVO> categories = toCategories(root.get("categories"));
        List<AiToolSceneVO> scenes = toScenes(root.get("scenes"));
        Map<String, AiToolRouteMetaVO> routeMeta = toRouteMeta(root.get("routeMeta"));
        List<AiToolItemVO> tools = toTools(root.get("tools"));
        List<String> recentToolIds = toTextList(root.get("recentToolIds"));

        return AiToolCatalogVO.builder()
                .categories(categories)
                .scenes(scenes)
                .menuSections(buildMenuSections(categories))
                .routeMeta(routeMeta)
                .tools(tools)
                .recentToolIds(recentToolIds)
                .build();
    }

    private JsonNode readCatalogRoot() {
        try {
            return OBJECT_MAPPER.readTree(ClassPathTextResources.readUtf8(CATALOG_RESOURCE_PATH));
        } catch (IOException ex) {
            throw new BusinessException(Code.ERROR, ex);
        }
    }

    private List<AiToolCategoryVO> toCategories(JsonNode node) {
        List<AiToolCategoryVO> result = new ArrayList<>();
        for (JsonNode item : arrayItems(node)) {
            result.add(AiToolCategoryVO.builder()
                    .key(text(item, "key"))
                    .label(text(item, "label"))
                    .description(text(item, "description"))
                    .iconKey(text(item, "iconKey"))
                    .source(text(item, "source"))
                .build());
        }
        return result;
    }

    private List<AiToolCategoryVO> toCategories(List<TbAiToolMenu> rows) {
        List<AiToolCategoryVO> result = new ArrayList<>();
        for (TbAiToolMenu row : rows) {
            result.add(AiToolCategoryVO.builder()
                    .key(text(row.getMenuKey()))
                    .label(text(row.getLabel()))
                    .description(text(row.getDescription()))
                    .iconKey(text(row.getIconKey()))
                    .source(text(row.getSource()))
                    .build());
        }
        return result;
    }

    private List<AiToolSceneVO> toScenes(List<TbAiToolScene> rows, Map<String, List<String>> menuKeysByScene) {
        List<AiToolSceneVO> result = new ArrayList<>();
        for (TbAiToolScene row : rows) {
            List<String> menuKeys = menuKeysByScene.getOrDefault(sceneIdentity(row.getSource(), row.getSceneKey()), List.of());
            result.add(AiToolSceneVO.builder()
                    .source(text(row.getSource()))
                    .category(firstText(menuKeys))
                    .menuKeys(menuKeys)
                    .key(text(row.getSceneKey()))
                    .label(text(row.getLabel()))
                    .mediaTypes(toTextList(row.getMediaTypesJson()))
                    .build());
        }
        return result;
    }

    private List<AiToolItemVO> toToolItems(
            List<TbAiToolItem> rows,
            Map<String, List<String>> sceneKeysByTool,
            Map<String, List<String>> menuKeysByTool
    ) {
        List<AiToolItemVO> result = new ArrayList<>();
        for (TbAiToolItem row : rows) {
            JsonNode metaNode = jsonObject(row.getMetaJson());
            String menuKey = text(row.getPrimaryMenuKey());
            String sceneKey = text(row.getPrimarySceneKey());
            List<String> sceneKeys = defaultTextList(sceneKeysByTool.get(row.getToolId()), sceneKey);
            List<String> menuKeys = defaultTextList(menuKeysByTool.get(row.getToolId()), menuKey);
            List<String> mediaTypes = defaultTextList(toTextList(row.getMediaTypesJson()), toTextList(metaNode.get("mediaTypes")));
            result.add(AiToolItemVO.builder()
                    .id(text(row.getToolId()))
                    .name(text(row.getName()))
                    .description(text(row.getDescription()))
                    .actionLabel(defaultText(row.getActionLabel(), actionLabel(row.getSource())))
                    .category(menuKey)
                    .categoryKeys(defaultTextList(menuKeys, menuKey))
                    .menuKeys(defaultTextList(menuKeys, menuKey))
                    .domain(text(row.getDomain()))
                    .favorite(Optional.ofNullable(row.getFavorite()).orElse(false))
                    .iconKey(text(row.getIconKey()))
                    .logoUrl(text(row.getLogoUrl()))
                    .mediaTypes(mediaTypes)
                    .meta(defaultText(row.getMeta(), row.getApplicableScenarios()))
                    .reviewStatus(defaultText(row.getReviewStatus(), REVIEW_APPROVED))
                    .scene(sceneKey)
                    .sceneKeys(defaultTextList(sceneKeys, sceneKey))
                    .source(text(row.getSource()))
                    .tags(toTags(row.getTagsJson()))
                    .url(text(row.getUrl()))
                    .build());
        }
        return result;
    }

    private Map<String, List<String>> buildMenuKeysByScene(List<TbAiToolSceneMenu> rows) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        for (TbAiToolSceneMenu row : rows) {
            String sceneIdentity = sceneIdentity(row.getSource(), row.getSceneKey());
            appendDistinct(result, sceneIdentity, row.getMenuKey());
        }
        return result;
    }

    private Map<String, List<String>> buildSceneKeysByTool(List<TbAiToolItemScene> rows) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        for (TbAiToolItemScene row : rows) {
            appendDistinct(result, row.getToolId(), row.getSceneKey());
        }
        return result;
    }

    private Map<String, List<String>> buildMenuKeysByTool(
            List<TbAiToolItemScene> rows,
            Map<String, List<String>> menuKeysByScene
    ) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        for (TbAiToolItemScene row : rows) {
            List<String> menuKeys = menuKeysByScene.getOrDefault(sceneIdentity(row.getSource(), row.getSceneKey()), List.of());
            for (String menuKey : menuKeys) {
                appendDistinct(result, row.getToolId(), menuKey);
            }
        }
        return result;
    }

    private void appendDistinct(Map<String, List<String>> result, String key, String value) {
        String nextValue = text(value);
        if (text(key).isBlank() || nextValue.isBlank()) {
            return;
        }
        List<String> values = result.computeIfAbsent(key, ignored -> new ArrayList<>());
        if (!values.contains(nextValue)) {
            values.add(nextValue);
        }
    }

    private Map<String, AiToolRouteMetaVO> buildRouteMeta(List<AiToolCategoryVO> categories) {
        Map<String, AiToolRouteMetaVO> result = new LinkedHashMap<>();
        for (AiToolCategoryVO category : categories) {
            result.put(category.getSource() + ":" + category.getKey(), AiToolRouteMetaVO.builder()
                    .title(category.getLabel())
                    .description(category.getDescription())
                    .tagLabels(routeTags(category))
                    .build());
        }
        return result;
    }

    private List<String> buildRecentToolIds(List<AiToolItemVO> tools) {
        List<String> result = new ArrayList<>();
        for (AiToolItemVO tool : tools) {
            if (REVIEW_APPROVED.equals(tool.getReviewStatus()) && !tool.getId().isBlank()) {
                result.add(tool.getId());
            }
            if (result.size() >= RECENT_TOOL_LIMIT) {
                break;
            }
        }
        return result;
    }

    private List<AiToolTagVO> routeTags(AiToolCategoryVO category) {
        if (SOURCE_INTERNAL.equals(category.getSource())) {
            return List.of(
                    AiToolTagVO.builder().label("站内执行").tone("purple").build(),
                    AiToolTagVO.builder().label("工作台").tone("green").build()
            );
        }
        return List.of(
                AiToolTagVO.builder().label("访问官网").tone("blue").build(),
                AiToolTagVO.builder().label("本地 Logo").tone("green").build(),
                AiToolTagVO.builder().label(category.getLabel()).build()
        );
    }

    private List<AiToolSceneVO> toScenes(JsonNode node) {
        List<AiToolSceneVO> result = new ArrayList<>();
        for (JsonNode item : arrayItems(node)) {
            result.add(AiToolSceneVO.builder()
                    .source(text(item, "source"))
                    .category(text(item, "category"))
                    .menuKeys(defaultTextList(item.get("menuKeys"), text(item, "category")))
                    .key(text(item, "key"))
                    .label(text(item, "label"))
                    .mediaTypes(toTextList(item.get("mediaTypes")))
                    .build());
        }
        return result;
    }

    private Map<String, AiToolRouteMetaVO> toRouteMeta(JsonNode node) {
        Map<String, AiToolRouteMetaVO> result = new LinkedHashMap<>();
        if (node == null || !node.isObject()) {
            return result;
        }

        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            JsonNode value = field.getValue();
            result.put(field.getKey(), AiToolRouteMetaVO.builder()
                    .title(text(value, "title"))
                    .description(text(value, "description"))
                    .tagLabels(toTags(value.get("tagLabels")))
                    .build());
        }
        return result;
    }

    private List<AiToolItemVO> toTools(JsonNode node) {
        List<AiToolItemVO> result = new ArrayList<>();
        for (JsonNode item : arrayItems(node)) {
            result.add(AiToolItemVO.builder()
                    .id(text(item, "id"))
                    .name(text(item, "name"))
                    .description(text(item, "description"))
                    .actionLabel(text(item, "actionLabel"))
                    .category(text(item, "category"))
                    .categoryKeys(defaultTextList(item.get("categoryKeys"), text(item, "category")))
                    .menuKeys(defaultTextList(item.get("menuKeys"), text(item, "category")))
                    .domain(text(item, "domain"))
                    .favorite(booleanValue(item, "favorite"))
                    .iconKey(text(item, "iconKey"))
                    .logoUrl(text(item, "logoUrl"))
                    .mediaTypes(toTextList(item.get("mediaTypes")))
                    .meta(text(item, "meta"))
                    .reviewStatus(text(item, "reviewStatus"))
                    .scene(text(item, "scene"))
                    .sceneKeys(defaultTextList(item.get("sceneKeys"), text(item, "scene")))
                    .source(text(item, "source"))
                    .tags(toTags(item.get("tags")))
                    .url(text(item, "url"))
                    .build());
        }
        return result;
    }

    private List<AiToolMenuSectionVO> buildMenuSections(List<AiToolCategoryVO> categories) {
        return List.of(
                AiToolMenuSectionVO.builder()
                        .key("personal")
                        .label("个人")
                        .items(List.of(AiToolMenuItemVO.builder()
                                .key("favorites")
                                .label("我的收藏")
                                .iconKey(ICON_STAR)
                                .path(toolPath(null, null, VIEW_FAVORITES))
                                .view(VIEW_FAVORITES)
                                .build()))
                        .build(),
                AiToolMenuSectionVO.builder()
                        .key(SOURCE_EXTERNAL)
                        .label("站外工具")
                        .items(categoryMenuItems(categories, SOURCE_EXTERNAL))
                        .build(),
                AiToolMenuSectionVO.builder()
                        .key(SOURCE_INTERNAL)
                        .label("站内工具")
                        .items(categoryMenuItems(categories, SOURCE_INTERNAL))
                        .build()
        );
    }

    private List<AiToolMenuItemVO> categoryMenuItems(List<AiToolCategoryVO> categories, String source) {
        List<AiToolMenuItemVO> result = new ArrayList<>();
        for (AiToolCategoryVO category : categories) {
            if (!source.equals(category.getSource()) || CATEGORY_ALL.equals(category.getKey())) {
                continue;
            }
            result.add(AiToolMenuItemVO.builder()
                    .key(source + "-" + category.getKey())
                    .label(category.getLabel())
                    .iconKey(category.getIconKey())
                    .path(toolPath(source, category.getKey(), VIEW_TOOLS))
                    .source(source)
                    .category(category.getKey())
                    .view(VIEW_TOOLS)
                    .build());
        }
        return result;
    }

    private String toolPath(String source, String category, String view) {
        if (VIEW_FAVORITES.equals(view)) {
            return AI_TOOLS_PATH + "?view=" + VIEW_FAVORITES;
        }
        return AI_TOOLS_PATH + "?source=" + source + "&category=" + category;
    }

    private List<AiToolTagVO> toTags(JsonNode node) {
        List<AiToolTagVO> result = new ArrayList<>();
        for (JsonNode item : arrayItems(node)) {
            result.add(AiToolTagVO.builder()
                    .label(text(item, "label"))
                    .tone(text(item, "tone"))
                    .build());
        }
        return result;
    }

    private List<AiToolTagVO> toTags(String tagsJson) {
        String value = text(tagsJson);
        if (value.isBlank()) {
            return List.of();
        }
        try {
            return toTags(OBJECT_MAPPER.readTree(value));
        } catch (IOException ex) {
            log.warn("AI 工具标签 JSON 解析失败。", ex);
            return List.of();
        }
    }

    private List<String> toTextList(JsonNode node) {
        List<String> result = new ArrayList<>();
        for (JsonNode item : arrayItems(node)) {
            String value = JsonPayloads.nodeText(item);
            if (!value.isBlank()) {
                result.add(value);
            }
        }
        return result;
    }

    private List<String> toTextList(String json) {
        String value = text(json);
        if (value.isBlank()) {
            return List.of();
        }
        try {
            return toTextList(OBJECT_MAPPER.readTree(value));
        } catch (IOException ex) {
            log.warn("AI 工具 JSON 数组解析失败。", ex);
            return List.of();
        }
    }

    private List<String> defaultTextList(JsonNode node, String fallback) {
        List<String> result = toTextList(node);
        if (!result.isEmpty()) {
            return result;
        }
        String value = text(fallback);
        return value.isBlank() ? List.of() : List.of(value);
    }

    private List<String> defaultTextList(List<String> values, String fallback) {
        if (values != null && !values.isEmpty()) {
            return values;
        }
        String value = text(fallback);
        return value.isBlank() ? List.of() : List.of(value);
    }

    private List<String> defaultTextList(List<String> values, List<String> fallback) {
        if (values != null && !values.isEmpty()) {
            return values;
        }
        return fallback == null ? List.of() : fallback;
    }

    private String firstText(List<String> values) {
        return values == null || values.isEmpty() ? "" : text(values.get(0));
    }

    private JsonNode jsonObject(String json) {
        String value = text(json);
        if (value.isBlank()) {
            return OBJECT_MAPPER.createObjectNode();
        }
        try {
            JsonNode node = OBJECT_MAPPER.readTree(value);
            return node == null || !node.isObject() ? OBJECT_MAPPER.createObjectNode() : node;
        } catch (IOException ex) {
            log.warn("AI 工具扩展元数据 JSON 解析失败。", ex);
            return OBJECT_MAPPER.createObjectNode();
        }
    }

    private List<JsonNode> arrayItems(JsonNode node) {
        List<JsonNode> result = new ArrayList<>();
        if (node == null || !node.isArray()) {
            return result;
        }
        for (JsonNode item : node) {
            result.add(item);
        }
        return result;
    }

    private String text(JsonNode node, String field) {
        return JsonPayloads.textField(node, field);
    }

    private String text(String value) {
        return value == null ? "" : value;
    }

    private String defaultText(String value, String fallback) {
        String nextValue = text(value).trim();
        return nextValue.isEmpty() ? text(fallback) : nextValue;
    }

    private String actionLabel(String source) {
        return SOURCE_INTERNAL.equals(source) ? INTERNAL_ACTION_LABEL : EXTERNAL_ACTION_LABEL;
    }

    private String sceneIdentity(String source, String sceneKey) {
        return text(source) + ":" + text(sceneKey);
    }

    private Boolean booleanValue(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull()) {
            return false;
        }
        return value.asBoolean(false);
    }
}
