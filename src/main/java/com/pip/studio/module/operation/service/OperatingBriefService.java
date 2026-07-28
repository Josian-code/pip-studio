package com.pip.studio.module.operation.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.content.model.dto.OperatingBriefContentSummaryDTO;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.entity.TbOperatingBriefSnapshot;
import com.pip.studio.module.operation.mapper.TbOperatingBriefSnapshotMapper;
import com.pip.studio.module.operation.model.dto.OperatingBriefSnapshotRefDTO;
import com.pip.studio.module.operation.model.vo.OperatingBriefVO;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * 运营上下文快照用例服务。
 */
@Service
@RequiredArgsConstructor
public class OperatingBriefService {

    public static final String SOURCE_TYPE_PLATFORM_ACCOUNT = "platformAccount";
    private static final String STATUS_ACTIVE = "active";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final TbOperatingBriefSnapshotMapper operatingBriefSnapshotMapper;
    private final ContentService contentService;
    private final WorkspaceService workspaceApplicationService;
    private final PlatformAccountService platformAccountService;

    /**
     * 按当前工作空间上下文创建运营上下文快照。
     *
     * @param context        工作空间上下文
     * @param snapshotReason 快照原因
     * @return 快照记录；没有当前账号时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public TbOperatingBriefSnapshot createSnapshotForContext(WorkspaceRequestContext context, String snapshotReason) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null || context.getActivePlatformAccountId() == null) {
            return null;
        }
        PlatformAccountShellDTO platformAccount = platformAccountService.shellForContext(context, context.getActivePlatformAccountId());
        if (platformAccount == null) {
            return null;
        }
        return createSnapshot(context, platformAccount, snapshotReason);
    }

    /**
     * 按当前工作空间上下文创建运营上下文快照并返回跨模块引用。
     *
     * @param context        工作空间上下文
     * @param snapshotReason 快照原因
     * @return 快照引用；没有当前账号时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public OperatingBriefSnapshotRefDTO createSnapshotRefForContext(WorkspaceRequestContext context, String snapshotReason) {
        return toSnapshotRef(createSnapshotForContext(context, snapshotReason));
    }

    /**
     * 查询快照详情。
     *
     * @param workspaceId    工作空间 ID
     * @param snapshotId     快照 ID
     * @param operatorUserId 操作者用户 ID
     * @return 快照记录
     */
    public TbOperatingBriefSnapshot getSnapshot(Long workspaceId, Long snapshotId, Long operatorUserId) {
        if (!workspaceApplicationService.isActiveMember(workspaceId, operatorUserId)) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return requireSnapshot(workspaceId, snapshotId);
    }

    /**
     * 查询快照详情并返回 HTTP 展示对象。
     *
     * @param workspaceId    工作空间 ID
     * @param snapshotId     快照 ID
     * @param operatorUserId 操作者用户 ID
     * @return 快照响应
     */
    public OperatingBriefVO getSnapshotResponse(Long workspaceId, Long snapshotId, Long operatorUserId) {
        return toOperatingBriefVO(getSnapshot(workspaceId, snapshotId, operatorUserId));
    }

    /**
     * 按当前工作空间上下文创建运营上下文快照并返回 HTTP 展示对象。
     *
     * @param context        工作空间上下文
     * @param snapshotReason 快照原因
     * @return 快照响应
     */
    @Transactional(rollbackFor = Exception.class)
    public OperatingBriefVO createSnapshotForContextResponse(WorkspaceRequestContext context, String snapshotReason) {
        TbOperatingBriefSnapshot snapshot = createSnapshotForContext(context, snapshotReason);
        if (snapshot == null) {
            throw new BusinessException(Code.OPERATING_BRIEF_INVALID);
        }
        return toOperatingBriefVO(snapshot);
    }

    /**
     * 校验并返回指定工作空间下的快照。
     *
     * @param workspaceId 工作空间 ID
     * @param snapshotId  快照 ID
     * @return 快照记录
     */
    public TbOperatingBriefSnapshot requireSnapshot(Long workspaceId, Long snapshotId) {
        TbOperatingBriefSnapshot snapshot = operatingBriefSnapshotMapper.selectOne(new LambdaQueryWrapper<TbOperatingBriefSnapshot>()
                .eq(TbOperatingBriefSnapshot::getWorkspaceId, workspaceId)
                .eq(TbOperatingBriefSnapshot::getId, snapshotId)
                .last("limit 1"));
        if (snapshot == null) {
            throw new BusinessException(Code.OPERATING_BRIEF_NOT_FOUND);
        }
        return snapshot;
    }

    /**
     * 构造可放入 prompt 的运营上下文文本。
     *
     * @param snapshot 快照
     * @param maxChars 最大字符数
     * @return brief 文本
     */
    public String briefPromptText(TbOperatingBriefSnapshot snapshot, int maxChars) {
        if (snapshot == null || blank(snapshot.getBriefJson()).isBlank()) {
            return "";
        }
        return briefPromptText(snapshot.getId(), snapshot.getBriefJson(), maxChars);
    }

    /**
     * 构造可放入 prompt 的运营上下文文本。
     *
     * @param snapshot 快照引用
     * @param maxChars 最大字符数
     * @return brief 文本
     */
    public String briefPromptText(OperatingBriefSnapshotRefDTO snapshot, int maxChars) {
        if (snapshot == null || blank(snapshot.briefJson()).isBlank()) {
            return "";
        }
        return briefPromptText(snapshot.operatingBriefSnapshotId(), snapshot.briefJson(), maxChars);
    }

    private String briefPromptText(Long snapshotId, String briefJson, int maxChars) {
        JsonNode brief;
        try {
            brief = OBJECT_MAPPER.readTree(briefJson);
            if (brief == null || !brief.isObject()) {
                return "";
            }
        } catch (Exception ignored) {
            return "";
        }
        String text = String.join("\n",
                "OperatingBriefSnapshotId：" + snapshotId,
                "账号名：" + jsonTextDefault(brief, "accountName", "未命名账号"),
                "主题方向：" + arrayText(brief.get("topics")),
                "目标读者：" + jsonTextDefault(brief, "audience", "未配置"),
                "写作人格：" + jsonTextDefault(brief, "writingPersona", "未配置"),
                "语气：" + jsonTextDefault(brief, "tone", "未配置"),
                "风格说明：" + jsonTextDefault(brief, "styleProfile", "未配置"),
                "贴图默认配置：" + jsonNodeText(brief.get("stickerDefaults")),
                "最近内容摘要：" + arrayText(brief.get("recentContent")),
                "最近热点偏好：" + jsonNodeText(brief.get("recentHotspotPreference"))
        ).strip();
        return clip(text, maxChars);
    }

    private TbOperatingBriefSnapshot createSnapshot(WorkspaceRequestContext context, PlatformAccountShellDTO platformAccount, String snapshotReason) {
        if (context == null || platformAccount == null) {
            return null;
        }
        ObjectNode briefJson = buildBriefJson(context, platformAccount);
        String briefJsonText = briefJson.toString();
        TbOperatingBriefSnapshot snapshot = new TbOperatingBriefSnapshot();
        snapshot.setWorkspaceId(context.getWorkspaceId());
        snapshot.setPlatformAccountId(platformAccount.getId());
        snapshot.setSourceType(SOURCE_TYPE_PLATFORM_ACCOUNT);
        snapshot.setSourceRefId(platformAccount.getId());
        snapshot.setAccountName(blankDefault(platformAccount.getName(), "未命名平台账号"));
        snapshot.setBriefJson(briefJsonText);
        snapshot.setSourceHash(sha256(briefJsonText));
        snapshot.setSnapshotReason(blankDefault(snapshotReason, "unknown"));
        snapshot.setStatus(STATUS_ACTIVE);
        snapshot.setTraceId(blankDefault(context.getTraceId(), UUID.randomUUID().toString()));
        snapshot.setMetaJson("{}");
        snapshot.setCreateUserId(context.getOperatorUserId());
        snapshot.setUpdateUserId(context.getOperatorUserId());
        snapshot.setCreateTime(LocalDateTime.now());
        snapshot.setUpdateTime(LocalDateTime.now());
        operatingBriefSnapshotMapper.insert(snapshot);
        return snapshot;
    }

    private OperatingBriefVO toOperatingBriefVO(TbOperatingBriefSnapshot snapshot) {
        return OperatingBriefVO.builder()
                .operatingBriefSnapshotId(snapshot.getId())
                .workspaceId(snapshot.getWorkspaceId())
                .platformAccountId(snapshot.getPlatformAccountId())
                .sourceType(snapshot.getSourceType())
                .sourceRefId(snapshot.getSourceRefId())
                .accountName(snapshot.getAccountName())
                .briefJson(snapshot.getBriefJson())
                .sourceHash(snapshot.getSourceHash())
                .snapshotReason(snapshot.getSnapshotReason())
                .status(snapshot.getStatus())
                .traceId(snapshot.getTraceId())
                .createTime(snapshot.getCreateTime())
                .updateTime(snapshot.getUpdateTime())
                .build();
    }

    private OperatingBriefSnapshotRefDTO toSnapshotRef(TbOperatingBriefSnapshot snapshot) {
        if (snapshot == null || snapshot.getId() == null) {
            return null;
        }
        return new OperatingBriefSnapshotRefDTO(
                snapshot.getId(),
                snapshot.getWorkspaceId(),
                snapshot.getPlatformAccountId(),
                snapshot.getSourceType(),
                snapshot.getSourceRefId(),
                snapshot.getAccountName(),
                snapshot.getBriefJson(),
                snapshot.getSourceHash(),
                snapshot.getSnapshotReason(),
                snapshot.getStatus(),
                snapshot.getTraceId(),
                snapshot.getCreateTime(),
                snapshot.getUpdateTime()
        );
    }

    private ObjectNode buildBriefJson(WorkspaceRequestContext context, PlatformAccountShellDTO platformAccount) {
        ObjectNode brief = OBJECT_MAPPER.createObjectNode();
        brief.put("accountName", blankDefault(platformAccount.getName(), "未命名平台账号"));
        brief.put("platformKey", blankDefault(platformAccount.getPlatformKey(), PlatformAccountService.PLATFORM_WECHAT_MP));
        brief.set("topics", textArray(platformAccount.getTopics()));
        brief.put("audience", blank(platformAccount.getAudience()));
        brief.put("writingPersona", blank(platformAccount.getWritingPersona()));
        brief.put("styleProfile", blank(platformAccount.getStyleProfile()));
        brief.put("tone", blank(platformAccount.getTone()));
        brief.put("notes", blank(platformAccount.getNotes()));
        brief.set("stickerDefaults", stickerDefaults(platformAccount));
        brief.set("recentContent", recentContent(context.getWorkspaceId(), platformAccount.getId()));
        brief.set("recentHotspotPreference", recentHotspotPreference(context.getWorkspaceId(), platformAccount));
        brief.put("source", SOURCE_TYPE_PLATFORM_ACCOUNT);
        brief.put("snapshotTime", LocalDateTime.now().toString());
        return brief;
    }

    private ObjectNode stickerDefaults(PlatformAccountShellDTO account) {
        ObjectNode defaults = OBJECT_MAPPER.createObjectNode();
        defaults.put("imageCount", account.getStickerDefaultImageCount() == null ? 3 : account.getStickerDefaultImageCount());
        defaults.put("ratio", blankDefault(account.getStickerDefaultRatio(), "1280:1707"));
        defaults.put("captionWords", account.getStickerDefaultCaptionWords() == null ? 120 : account.getStickerDefaultCaptionWords());
        defaults.put("notes", blank(account.getStickerNotes()));
        return defaults;
    }

    private ArrayNode recentContent(Long workspaceId, Long platformAccountId) {
        ArrayNode result = OBJECT_MAPPER.createArrayNode();
        List<OperatingBriefContentSummaryDTO> items = contentService.listOperatingBriefRecentContent(workspaceId, platformAccountId, 5);
        for (OperatingBriefContentSummaryDTO item : items == null ? List.<OperatingBriefContentSummaryDTO>of() : items) {
            ObjectNode row = OBJECT_MAPPER.createObjectNode();
            row.put("contentItemId", item.contentItemId());
            row.put("contentType", item.contentType());
            row.put("title", blank(item.title()));
            row.put("summary", clip(blank(item.summary()), 160));
            row.put("status", blank(item.status()));
            result.add(row);
        }
        return result;
    }

    private ObjectNode recentHotspotPreference(Long workspaceId, PlatformAccountShellDTO account) {
        ObjectNode preference = OBJECT_MAPPER.createObjectNode();
        preference.set("topics", textArray(account.getTopics()));
        ArrayNode recentHotspots = OBJECT_MAPPER.createArrayNode();
        preference.set("recentHotspots", recentHotspots);
        return preference;
    }

    private ArrayNode textArray(List<String> values) {
        ArrayNode result = OBJECT_MAPPER.createArrayNode();
        for (String text : values == null ? List.<String>of() : values) {
            String normalized = blank(text);
            if (!normalized.isBlank()) {
                result.add(normalized);
            }
        }
        return result;
    }

    private ArrayNode textArray(String value) {
        ArrayNode result = OBJECT_MAPPER.createArrayNode();
        for (String text : OperationPayloads.parseTextArray(value)) {
            result.add(text);
        }
        return result;
    }

    private String arrayText(JsonNode array) {
        if (array == null || !array.isArray() || array.isEmpty()) {
            return "[]";
        }
        return array.toString();
    }

    private String jsonTextDefault(JsonNode object, String fieldName, String defaultValue) {
        if (object == null || !object.isObject()) {
            return defaultValue;
        }
        JsonNode value = object.get(fieldName);
        String text = value == null || value.isNull() ? "" : value.asText();
        return text.isBlank() ? defaultValue : text;
    }

    private String jsonNodeText(JsonNode value) {
        return value == null || value.isNull() ? "null" : value.toString();
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ignored) {
            return Integer.toHexString(value.hashCode());
        }
    }

    private String clip(String value, int maxChars) {
        String text = blank(value);
        if (maxChars <= 0 || text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars);
    }

    private String blankDefault(Object value, Object defaultValue) {
        String text = blank(value);
        return text.isBlank() ? blank(defaultValue) : text;
    }

    private String blank(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
