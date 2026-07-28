package com.pip.studio.module.operation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.content.model.dto.ArticleWorkspaceArticleRefDTO;
import com.pip.studio.module.content.model.dto.ArticleWorkspaceDeleteResultDTO;
import com.pip.studio.module.content.model.dto.ArticleWorkspaceRowDTO;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.content.model.vo.ArticleDraftQuotaVO;
import com.pip.studio.module.content.model.vo.ArticleDraftsVO;
import com.pip.studio.module.content.model.vo.ArticleRecordsVO;
import com.pip.studio.module.content.model.vo.ArticleWorkspaceItemVO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 文章工作区服务，负责草稿箱和发布记录列表及删除规则。
 */
@Service
@RequiredArgsConstructor
public class ArticleWorkspaceService {

    /**
     * 文章工作区 payload 转换器。
     */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    /**
     * 已发布文章状态。
     */
    private static final String STATUS_PUBLISHED = "published";
    private static final String COMMAND_DELETE_DRAFT = "content.delete_draft";
    private static final String COMMAND_DELETE_ALL_DRAFTS = "content.delete_all_drafts";
    private static final String COMMAND_DELETE_RECORD = "publish.delete_record";
    private static final String COMMAND_DELETE_RECORDS_BY_KIND = "publish.delete_records_by_kind";

    private final ContentService contentApplicationService;
    private final JobService jobApplicationService;
    private final UserService userService;
    private final PlatformAccountService platformAccountService;
    private final WorkspaceService workspaceApplicationService;
    private final CommandService commandApplicationService;

    /**
     * 查询草稿箱 typed 数据。
     *
     * @param userId 当前用户 ID
     * @return 草稿箱响应
     */
    public ArticleDraftsVO drafts(Long userId) {
        return toDrafts(toCamelNode(draftsPayload(userId)));
    }

    /**
     * 查询草稿箱 typed 数据。
     *
     * @param user 当前用户
     * @return 草稿箱响应
     */
    private ObjectNode draftsPayload(Long userId) {
        PlatformAccountShellDTO account = platformAccountService.activeShell(userId);
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.put("ok", true);
        setValue(result, "session", userService.buildSession(userId));
        setValue(result, "account", account);
        result.set("drafts", articleRowsPayload(listDrafts(userId, account == null ? null : account.getId(), null)));
        result.set("draftQuota", draftQuotaPayload(draftQuotaStatus(userId)));
        return result;
    }

    /**
     * 查询发布记录 typed 数据。
     *
     * @param userId 当前用户 ID
     * @return 发布记录响应
     */
    public ArticleRecordsVO records(Long userId) {
        return toRecords(toCamelNode(recordsPayload(userId)));
    }

    /**
     * 查询发布记录 typed 数据。
     *
     * @param user 当前用户
     * @return 发布记录响应
     */
    private ObjectNode recordsPayload(Long userId) {
        PlatformAccountShellDTO account = platformAccountService.activeShell(userId);
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.put("ok", true);
        setValue(result, "session", userService.buildSession(userId));
        setValue(result, "account", account);
        result.set("records", articleRowsPayload(listRecords(userId, account == null ? null : account.getId())));
        return result;
    }

    /**
     * 删除单篇草稿并返回 typed 动作结果。
     *
     * @param userId    当前用户 ID
     * @param userName  当前用户名称
     * @param articleId 文章 ID
     * @param commandId 已确认 Command ID
     * @return typed 动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WorkspaceResult<ArticleDraftsVO> deleteDraft(Long userId, String userName, Long articleId, Long commandId) {
        return draftResult(deleteDraftOperation(userId, userName, articleId, commandId));
    }

    private WorkspaceOperationResult deleteDraftOperation(Long userId, String userName, Long articleId, Long commandId) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(userId, articleId);
        if (resolved.articleRef() == null) {
            return operationFailure(resolved.code());
        }
        requireApprovedDeleteCommand(userId, userName, commandId, COMMAND_DELETE_DRAFT);
        if (countActiveTasks(List.of(articleId)) > 0) {
            ObjectNode payload = draftsPayload(userId);
            payload.put("message", "这篇草稿还有执行中的任务，请先到任务中心取消后再删除。");
            payload.put("deleted", false);
            return operationResult(Code.TASK_STATUS_INVALID, payload);
        }
        jobApplicationService.deleteArticleJobsByArticleIds(userId, List.of(articleId));
        ArticleWorkspaceDeleteResultDTO deleteResult = contentApplicationService.deleteDraftWorkspaceArticle(userId, articleId);
        ObjectNode payload = draftsPayload(userId);
        payload.put("message", deleteResult.message());
        payload.put("deleted", deleteResult.success());
        return operationResult(deleteResult.success() ? Code.SUCCESS : Code.STATUS_ERROR, payload);
    }

    /**
     * 删除全部草稿并返回 typed 动作结果。
     *
     * @param userId    当前用户 ID
     * @param userName  当前用户名称
     * @param commandId 已确认 Command ID
     * @return typed 动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WorkspaceResult<ArticleDraftsVO> deleteAllDrafts(Long userId, String userName, Long commandId) {
        return draftResult(deleteAllDraftsOperation(userId, userName, commandId));
    }

    /**
     * 删除当前账号下全部草稿，并返回刷新后的草稿箱数据。
     *
     * @param userId    当前用户 ID
     * @param userName  当前用户名称
     * @param commandId 已确认 Command ID
     * @return 删除动作响应
     */
    private WorkspaceOperationResult deleteAllDraftsOperation(Long userId, String userName, Long commandId) {
        requireApprovedDeleteCommand(userId, userName, commandId, COMMAND_DELETE_ALL_DRAFTS);
        PlatformAccountShellDTO account = platformAccountService.activeShell(userId);
        List<Long> draftIds = contentApplicationService.listDraftArticleIds(userId, account == null ? null : account.getId());
        if (draftIds.isEmpty()) {
            ObjectNode payload = draftsPayload(userId);
            payload.put("message", "当前草稿箱没有可删除的草稿。");
            payload.put("deleted", true);
            payload.put("deletedCount", 0);
            return operationResult(Code.SUCCESS, payload);
        }
        if (countActiveTasks(draftIds) > 0) {
            ObjectNode payload = draftsPayload(userId);
            payload.put("message", "草稿箱里还有执行中的任务，请先到任务中心取消后再一键删除。");
            payload.put("deleted", false);
            payload.put("deletedCount", 0);
            return operationResult(Code.TASK_STATUS_INVALID, payload);
        }
        jobApplicationService.deleteArticleJobsByArticleIds(userId, draftIds);
        ArticleWorkspaceDeleteResultDTO deleteResult = contentApplicationService.deleteDraftWorkspaceArticles(userId, draftIds);

        ObjectNode payload = draftsPayload(userId);
        payload.put("message", deleteResult.message());
        payload.put("deleted", deleteResult.success());
        payload.put("deletedCount", deleteResult.deletedCount());
        return operationResult(deleteResult.success() ? Code.SUCCESS : Code.STATUS_ERROR, payload);
    }

    /**
     * 按类型删除发布记录并返回 typed 动作结果。
     *
     * @param userId    当前用户 ID
     * @param userName  当前用户名称
     * @param kind      发布记录类型
     * @param commandId 已确认 Command ID
     * @return typed 动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WorkspaceResult<ArticleRecordsVO> deleteRecordsByKind(Long userId, String userName, String kind, Long commandId) {
        return recordsResult(deleteRecordsByKindOperation(userId, userName, kind, commandId));
    }

    /**
     * 按发布记录类型删除记录，并返回刷新后的发布记录数据。
     *
     * @param userId    当前用户 ID
     * @param userName  当前用户名称
     * @param kind      发布记录类型
     * @param commandId 已确认 Command ID
     * @return 删除动作响应
     */
    private WorkspaceOperationResult deleteRecordsByKindOperation(Long userId, String userName, String kind, Long commandId) {
        String recordKind = OperationPayloads.text(kind).toLowerCase();
        if (recordKind.isBlank()) {
            recordKind = "article";
        }
        if (!"article".equals(recordKind) && !"sticker".equals(recordKind)) {
            return operationFailure(Code.PARAM_VERIFY_FAILED);
        }
        requireApprovedDeleteCommand(userId, userName, commandId, COMMAND_DELETE_RECORDS_BY_KIND);
        if ("article".equals(recordKind)) {
            return deletePublishedRecords(userId);
        }
        ObjectNode payload = recordsPayload(userId);
        payload.put("message", "当前没有可删除的微信贴图号发布记录。");
        payload.put("deleted", true);
        payload.put("deletedCount", 0);
        return operationResult(Code.SUCCESS, payload);
    }

    /**
     * 删除单条发布记录并返回 typed 动作结果。
     *
     * @param userId    当前用户 ID
     * @param userName  当前用户名称
     * @param articleId 文章 ID
     * @param commandId 已确认 Command ID
     * @return typed 动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WorkspaceResult<ArticleRecordsVO> deleteRecord(Long userId, String userName, Long articleId, Long commandId) {
        return recordsResult(deleteRecordOperation(userId, userName, articleId, commandId));
    }

    /**
     * 删除单条发布记录，并返回刷新后的发布记录数据。
     *
     * @param userId    当前用户 ID
     * @param userName  当前用户名称
     * @param articleId 文章 ID
     * @param commandId 已确认 Command ID
     * @return 删除动作响应
     */
    private WorkspaceOperationResult deleteRecordOperation(Long userId, String userName, Long articleId, Long commandId) {
        requireApprovedDeleteCommand(userId, userName, commandId, COMMAND_DELETE_RECORD);
        PlatformAccountShellDTO account = platformAccountService.activeShell(userId);
        ArticleWorkspaceDeleteResultDTO deleteResult = deletePublishedRecord(articleId, userId, account == null ? null : account.getId());
        ObjectNode payload = recordsPayload(userId);
        payload.put("message", deleteResult.message());
        payload.put("deleted", deleteResult.success());
        return operationResult(deleteResult.success() ? Code.SUCCESS : Code.STATUS_ERROR, payload);
    }

    /**
     * 转换草稿动作结果。
     *
     * @param result 原始动作结果
     * @return typed 动作结果
     */
    WorkspaceResult<ArticleDraftsVO> draftResult(WorkspaceOperationResult result) {
        if (success(result)) {
            return new WorkspaceResult<>(toDrafts(result.payload()), Code.SUCCESS);
        }
        return new WorkspaceResult<>(null, code(result));
    }

    /**
     * 转换发布记录动作结果。
     *
     * @param result 原始动作结果
     * @return typed 动作结果
     */
    WorkspaceResult<ArticleRecordsVO> recordsResult(WorkspaceOperationResult result) {
        if (success(result)) {
            return new WorkspaceResult<>(toRecords(result.payload()), Code.SUCCESS);
        }
        return new WorkspaceResult<>(null, code(result));
    }

    /**
     * 读取动作结果中的提示文案。
     *
     * @param result 原始动作结果
     * @return 提示文案
     */
    String operationMessage(WorkspaceOperationResult result) {
        if (result == null) {
            return "";
        }
        String message = OperationPayloads.valueOrEmpty(result.message());
        if (!message.isBlank()) {
            return message;
        }
        JsonNode root = result.payload();
        return text(root == null ? null : root.get("message"));
    }

    /**
     * 将内部 JSON payload 收敛为 typed 动作结果。
     *
     * @param code    业务错误码
     * @param payload    内部动作 payload
     * @return typed 动作结果
     */
    WorkspaceOperationResult operationResult(Code code, JsonNode payload) {
        return new WorkspaceOperationResult(code, toCamelNode(payload));
    }

    WorkspaceOperationResult operationResult(Code code, JsonNode payload, String message) {
        return new WorkspaceOperationResult(code, toCamelNode(payload), message);
    }

    /**
     * 转换草稿箱响应。
     *
     * @param root lowerCamel 草稿箱 payload
     * @return typed 草稿箱响应
     */
    private ArticleDraftsVO toDrafts(JsonNode root) {
        return ArticleDraftsVO.builder()
                .ok(booleanValue(root.get("ok")))
                .session(field(root, "session"))
                .account(field(root, "account"))
                .drafts(items(root.get("drafts")))
                .draftQuota(toDraftQuota(root.get("draftQuota")))
                .message(text(root.get("message")))
                .deleted(booleanValue(root.get("deleted")))
                .deletedCount(integerValue(root.get("deletedCount")))
                .build();
    }

    /**
     * 转换发布记录响应。
     *
     * @param root lowerCamel 发布记录 payload
     * @return typed 发布记录响应
     */
    private ArticleRecordsVO toRecords(JsonNode root) {
        return ArticleRecordsVO.builder()
                .ok(booleanValue(root.get("ok")))
                .session(field(root, "session"))
                .account(field(root, "account"))
                .records(items(root.get("records")))
                .stickerRecords(items(root.get("stickerRecords")))
                .message(text(root.get("message")))
                .deleted(booleanValue(root.get("deleted")))
                .deletedCount(integerValue(root.get("deletedCount")))
                .build();
    }

    private ArticleDraftQuotaVO toDraftQuota(JsonNode node) {
        JsonNode value = node == null || node.isNull() ? OBJECT_MAPPER.createObjectNode() : node;
        return ArticleDraftQuotaVO.builder()
                .limit(longValue(value.get("limit")))
                .unlimited(booleanValue(value.get("unlimited")))
                .openDrafts(longValue(value.get("openDrafts")))
                .pendingGenerations(longValue(value.get("pendingGenerations")))
                .used(longValue(value.get("used")))
                .remaining(longValue(value.get("remaining")))
                .build();
    }

    private List<ArticleWorkspaceItemVO> items(JsonNode node) {
        List<ArticleWorkspaceItemVO> result = new ArrayList<>();
        if (node == null || !node.isArray()) {
            return result;
        }
        for (JsonNode item : node) {
            result.add(item(item));
        }
        return result;
    }

    private ArticleWorkspaceItemVO item(JsonNode node) {
        return ArticleWorkspaceItemVO.builder()
                .id(longValue(node.get("id")))
                .articleId(longValue(node.get("articleId")))
                .title(text(node.get("title")))
                .status(text(node.get("status")))
                .statusLabel(text(node.get("statusLabel")))
                .updatedAt(text(node.get("updatedAt")))
                .summary(text(node.get("summary")))
                .contentKind(text(node.get("contentKind")))
                .sourceType(text(node.get("sourceType")))
                .sourceTypeLabel(text(node.get("sourceTypeLabel")))
                .themeName(text(node.get("themeName")))
                .lastTaskId(longValue(node.get("lastTaskId")))
                .publishedMediaId(text(node.get("publishedMediaId")))
                .qualityLabel(text(node.get("qualityLabel")))
                .compositeScore(nullableField(node, "compositeScore"))
                .qualityHumanizerSummary(text(node.get("qualityHumanizerSummary")))
                .qualityHumanizerLabels(textList(node.get("qualityHumanizerLabels")))
                .coverUrl(text(node.get("coverUrl")))
                .draftId(longValue(node.get("draftId")))
                .stickerDraftId(longValue(node.get("stickerDraftId")))
                .detailUrl(text(node.get("detailUrl")))
                .publishUrl(text(node.get("publishUrl")))
                .recordKind(text(node.get("recordKind")))
                .recordUrl(text(node.get("recordUrl")))
                .build();
    }

    private JsonNode toCamelNode(JsonNode payload) {
        JsonNode source = payload == null || payload.isNull() ? OBJECT_MAPPER.createObjectNode() : payload;
        return camelize(source);
    }

    /**
     * 将明确 Java 对象转换为 Jackson JSON 节点。
     *
     * @param value 业务对象或空值
     * @return JSON 节点
     */
    private JsonNode valueNode(Object value) {
        return value == null ? OBJECT_MAPPER.getNodeFactory().nullNode() : OBJECT_MAPPER.valueToTree(value);
    }

    /**
     * 写入明确 Java 对象字段。
     *
     * @param target 目标对象节点
     * @param key    字段名
     * @param value  字段值
     */
    private void setValue(ObjectNode target, String key, Object value) {
        target.set(key, valueNode(value));
    }

    private JsonNode camelize(JsonNode node) {
        if (node == null || node.isNull()) {
            return node;
        }
        if (node.isArray()) {
            ArrayNode result = OBJECT_MAPPER.createArrayNode();
            node.forEach(item -> result.add(camelize(item)));
            return result;
        }
        if (node.isObject()) {
            ObjectNode result = OBJECT_MAPPER.createObjectNode();
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                result.set(camelKey(entry.getKey()), camelize(entry.getValue()));
            }
            return result;
        }
        return node;
    }

    private String camelKey(String key) {
        if (key == null || !key.contains("_")) {
            return key;
        }
        StringBuilder result = new StringBuilder();
        boolean upperNext = false;
        for (int index = 0; index < key.length(); index++) {
            char current = key.charAt(index);
            if (current == '_') {
                upperNext = true;
                continue;
            }
            if (upperNext) {
                result.append(Character.toUpperCase(current));
                upperNext = false;
            } else {
                result.append(current);
            }
        }
        return result.toString();
    }

    private JsonNode field(JsonNode root, String key) {
        if (root == null || root.isNull()) {
            return OBJECT_MAPPER.createObjectNode();
        }
        JsonNode value = root.get(key);
        return value == null || value.isNull() ? OBJECT_MAPPER.createObjectNode() : value;
    }

    private JsonNode nullableField(JsonNode root, String key) {
        if (root == null || root.isNull()) {
            return null;
        }
        JsonNode value = root.get(key);
        return value == null || value.isNull() ? null : value;
    }

    private String text(JsonNode node) {
        if (node == null || node.isNull()) {
            return "";
        }
        return node.isTextual() ? node.asText() : String.valueOf(node.asText(""));
    }

    private Long longValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.asLong();
        }
        String value = node.asText("");
        if (value.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private Integer integerValue(JsonNode node) {
        Long value = longValue(node);
        return value == null ? null : value.intValue();
    }

    private Integer integerValue(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        String text = OperationPayloads.text(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private Boolean booleanValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        String value = node.asText("").trim().toLowerCase();
        if (value.isBlank()) {
            return null;
        }
        return "1".equals(value) || "true".equals(value) || "yes".equals(value) || "on".equals(value);
    }

    private List<String> textList(JsonNode node) {
        List<String> result = new ArrayList<>();
        if (node == null || !node.isArray()) {
            return result;
        }
        for (JsonNode item : node) {
            String value = text(item);
            if (!value.isBlank()) {
                result.add(value);
            }
        }
        return result;
    }

    private boolean success(WorkspaceOperationResult result) {
        return result != null && Code.SUCCESS.equals(result.code());
    }

    private Code code(WorkspaceOperationResult result) {
        return result == null || result.code() == null ? Code.STATUS_ERROR : result.code();
    }

    /**
     * 查询用户草稿列表。
     *
     * @param userId    用户 ID
     * @param accountId 账号 ID，为空时不过滤账号
     * @param limit     返回数量限制
     * @return 草稿列表
     */
    public List<ArticleWorkspaceRowDTO> listDrafts(Long userId, Long accountId, Integer limit) {
        return contentApplicationService.listDraftWorkspaceRows(userId, accountId, limit);
    }

    /**
     * 构造文章工作区列表行快照。
     *
     * @param articles 文章列表
     * @return 文章工作区列表行快照
     */
    public List<ArticleWorkspaceRowDTO> articleRows(List<ArticleWorkspaceRowDTO> articles) {
        return articles == null ? List.of() : articles;
    }

    /**
     * 按文章 ID 构造文章工作区列表行快照。
     *
     * @param articleIds 文章 ID 列表
     * @return 文章工作区列表行快照
     */
    public List<ArticleWorkspaceRowDTO> articleRowsByArticleIds(List<Long> articleIds) {
        return contentApplicationService.articleWorkspaceRowsByIds(articleIds);
    }

    private ArrayNode articleRowsPayload(List<ArticleWorkspaceRowDTO> articles) {
        JsonNode rows = OBJECT_MAPPER.valueToTree(articleRows(articles == null ? List.of() : articles));
        return rows == null || !rows.isArray() ? OBJECT_MAPPER.createArrayNode() : (ArrayNode) rows;
    }

    /**
     * 删除当前账号下全部文章发布记录。
     *
     * @param userId 当前用户 ID
     * @return 删除动作响应
     */
    private WorkspaceOperationResult deletePublishedRecords(Long userId) {
        PlatformAccountShellDTO account = platformAccountService.activeShell(userId);
        List<Long> recordIds = contentApplicationService.listPublishedArticleIds(userId, account == null ? null : account.getId());
        if (recordIds.isEmpty()) {
            ObjectNode payload = recordsPayload(userId);
            payload.put("message", "当前没有可删除的微信公众号发布记录。");
            payload.put("deleted", true);
            payload.put("deletedCount", 0);
            return operationResult(Code.SUCCESS, payload);
        }
        jobApplicationService.deleteArticleJobsByArticleIds(userId, recordIds);
        ArticleWorkspaceDeleteResultDTO deleteResult = contentApplicationService.deletePublishedWorkspaceRecords(userId, recordIds);

        ObjectNode payload = recordsPayload(userId);
        payload.put("message", deleteResult.message());
        payload.put("deleted", deleteResult.success());
        payload.put("deletedCount", deleteResult.deletedCount());
        return operationResult(deleteResult.success() ? Code.SUCCESS : Code.STATUS_ERROR, payload);
    }

    /**
     * 删除单条文章发布记录。
     *
     * @param articleId 文章 ID
     * @param userId    用户 ID
     * @param accountId 当前账号 ID，为空时不过滤账号
     * @return 删除结果
     */
    private ArticleWorkspaceDeleteResultDTO deletePublishedRecord(Long articleId, Long userId, Long accountId) {
        ArticleWorkspaceDeleteResultDTO deleteResult = contentApplicationService.deletePublishedWorkspaceRecord(userId, articleId, accountId);
        if (deleteResult.success()) {
            jobApplicationService.deleteArticleJobsByArticleIds(userId, List.of(articleId));
        }
        return deleteResult;
    }

    /**
     * 查询发布记录列表。
     *
     * @param userId    用户 ID
     * @param accountId 账号 ID，为空时不过滤账号
     * @return 发布记录列表
     */
    private List<ArticleWorkspaceRowDTO> listRecords(Long userId, Long accountId) {
        return contentApplicationService.listPublishedWorkspaceRows(userId, accountId);
    }

    private void requireApprovedDeleteCommand(Long userId, String userName, Long commandId, String expectedCommandType) {
        if (commandId == null) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(
                userId,
                OperationPayloads.valueOrEmpty(userName)
        );
        CommandRefDTO command = commandApplicationService.requireApprovedCommandRef(workspaceId, commandId);
        if (!expectedCommandType.equals(command.commandType())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        if (!Objects.equals(command.operatorUserId(), userId)) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
    }

    /**
     * 构造草稿额度状态。
     *
     * @param userId 用户 ID
     * @return 草稿额度状态
     */
    public ArticleDraftQuotaVO draftQuotaStatus(Long userId) {
        long openDrafts = contentApplicationService.countOpenDrafts(userId);
        long pendingGenerations = jobApplicationService.countUserActiveArticleGenerationJobs(userId);
        return ArticleDraftQuotaVO.builder()
                .limit(null)
                .unlimited(true)
                .openDrafts(openDrafts)
                .pendingGenerations(pendingGenerations)
                .used(openDrafts + pendingGenerations)
                .remaining(null)
                .build();
    }

    private ObjectNode draftQuotaPayload(ArticleDraftQuotaVO quota) {
        ArticleDraftQuotaVO source = quota == null ? ArticleDraftQuotaVO.builder().unlimited(true).build() : quota;
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        putNullableLong(result, "limit", source.getLimit());
        result.put("unlimited", Boolean.TRUE.equals(source.getUnlimited()));
        result.put("openDrafts", source.getOpenDrafts() == null ? 0L : source.getOpenDrafts());
        result.put("pendingGenerations", source.getPendingGenerations() == null ? 0L : source.getPendingGenerations());
        result.put("used", source.getUsed() == null ? 0L : source.getUsed());
        putNullableLong(result, "remaining", source.getRemaining());
        return result;
    }

    /**
     * 写入可空长整数字段。
     *
     * @param target 目标 JSON 对象
     * @param key    字段名
     * @param value  字段值
     */
    private void putNullableLong(ObjectNode target, String key, Long value) {
        if (value == null) {
            target.putNull(key);
        } else {
            target.put(key, value);
        }
    }

    /**
     * 查询执行中的任务数量。
     *
     * @param articleIds 文章 ID 列表
     * @return 执行中任务数量
     */
    private long countActiveTasks(List<Long> articleIds) {
        if (articleIds == null || articleIds.isEmpty()) {
            return 0;
        }
        return jobApplicationService.countActiveArticleJobs(articleIds);
    }

    /**
     * 校验文章是否属于当前工作区。
     *
     * @param userId     用户 ID
     * @param articleId  文章 ID
     * @return 校验结果
     */
    private WorkspaceArticleResult resolveWorkspaceArticle(Long userId, Long articleId) {
        ArticleWorkspaceArticleRefDTO article = contentApplicationService.findArticleWorkspaceRef(articleId);
        if (article == null || !Objects.equals(article.userId(), userId)) {
            return new WorkspaceArticleResult(null, Code.ARTICLE_NOT_FOUND);
        }
        PlatformAccountShellDTO activeAccount = platformAccountService.activeShell(userId);
        if (activeAccount == null) {
            return new WorkspaceArticleResult(null, Code.ACCOUNT_NOT_BOUND);
        }
        if (!Objects.equals(article.accountId(), activeAccount.getId())) {
            return new WorkspaceArticleResult(null, Code.NOT_OPERATE_OTHERS);
        }
        return new WorkspaceArticleResult(article, Code.SUCCESS);
    }

    private PlatformAccountShellDTO platformAccount(Long platformAccountId, Long userId) {
        if (platformAccountId == null) {
            return null;
        }
        try {
            return platformAccountService.shellById(userId, platformAccountId);
        } catch (BusinessException ignored) {
            return null;
        }
    }

    private WorkspaceOperationResult operationFailure(Code code) {
        return operationResult(code == null ? Code.STATUS_ERROR : code, OBJECT_MAPPER.createObjectNode());
    }

    /**
     * 工作区动作 typed 响应结果。
     *
     * @param data       成功响应数据
     * @param code       业务错误码
     * @param <T>        成功响应类型
     */
    public record WorkspaceResult<T>(T data, Code code) {

        /**
         * 判断动作是否成功。
         *
         * @return 成功时返回 true
         */
        public boolean success() {
            return Code.SUCCESS.equals(code);
        }
    }

    /**
     * 动作接口响应结果。
     *
     * @param payload    lowerCamel 业务响应数据
     */
    record WorkspaceOperationResult(Code code, JsonNode payload, String message) {
        WorkspaceOperationResult {
            code = code == null ? Code.STATUS_ERROR : code;
            payload = payload == null ? OBJECT_MAPPER.createObjectNode() : payload;
            message = OperationPayloads.valueOrEmpty(message);
        }

        WorkspaceOperationResult(Code code, JsonNode payload) {
            this(code, payload, "");
        }
    }

    /**
     * 工作区文章校验结果。
     *
     * @param articleRef 文章引用快照
     * @param code       业务错误码
     */
    private record WorkspaceArticleResult(ArticleWorkspaceArticleRefDTO articleRef, Code code) {
    }
}
