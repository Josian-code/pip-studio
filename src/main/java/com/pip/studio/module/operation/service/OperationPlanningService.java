package com.pip.studio.module.operation.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.vo.CommandVO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.operation.model.form.ContentCalendarSlotCreateForm;
import com.pip.studio.module.operation.model.form.GrowthGoalCreateForm;
import com.pip.studio.module.operation.model.form.TopicIdeaCommandCreateForm;
import com.pip.studio.module.operation.model.form.TopicIdeaCreateForm;
import com.pip.studio.module.operation.model.form.TopicScoreCreateForm;
import com.pip.studio.module.operation.model.vo.ContentCalendarSlotVO;
import com.pip.studio.module.operation.model.vo.GrowthGoalVO;
import com.pip.studio.module.operation.model.vo.TopicIdeaVO;
import com.pip.studio.module.operation.model.vo.TopicScoreVO;
import com.pip.studio.module.operation.model.dto.ScheduledCalendarSlotRecord;
import com.pip.studio.module.operation.entity.TbContentCalendarSlot;
import com.pip.studio.module.operation.mapper.TbContentCalendarSlotMapper;
import com.pip.studio.module.operation.entity.TbGrowthGoal;
import com.pip.studio.module.operation.mapper.TbGrowthGoalMapper;
import com.pip.studio.module.operation.entity.TbTopicIdea;
import com.pip.studio.module.operation.mapper.TbTopicIdeaMapper;
import com.pip.studio.module.operation.entity.TbTopicScore;
import com.pip.studio.module.operation.mapper.TbTopicScoreMapper;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 运营目标、选题和日历用例服务。
 */
@Service
@RequiredArgsConstructor
public class OperationPlanningService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final TbGrowthGoalMapper growthGoalMapper;
    private final TbTopicIdeaMapper topicIdeaMapper;
    private final TbTopicScoreMapper topicScoreMapper;
    private final TbContentCalendarSlotMapper contentCalendarSlotMapper;
    private final ContentService contentApplicationService;
    private final WorkspaceService workspaceApplicationService;
    private final CommandService commandApplicationService;

    @Transactional(rollbackFor = Exception.class)
    public TbGrowthGoal createGrowthGoal(WorkspaceRequestContext context, GrowthGoalCreateForm request) {
        requireWorkspaceMember(context);
        TbGrowthGoal goal = new TbGrowthGoal();
        goal.setWorkspaceId(context.getWorkspaceId());
        goal.setPlatformAccountId(request.getPlatformAccountId() == null ? context.getActivePlatformAccountId() : request.getPlatformAccountId());
        goal.setGoalType(request.getGoalType().trim());
        goal.setTitle(request.getTitle().trim());
        goal.setDescription(blank(request.getDescription()));
        goal.setTargetMetric(blank(request.getTargetMetric()));
        goal.setTargetValue(units(request.getTargetValue()));
        goal.setCurrentValue(units(request.getCurrentValue()));
        goal.setStartDate(request.getStartDate());
        goal.setEndDate(request.getEndDate());
        goal.setStatus("active");
        goal.setTraceId(blank(context.getTraceId()));
        goal.setMetaJson(normalizeJson(request.getMetaJson(), "metaJson"));
        goal.setCreateUserId(context.getOperatorUserId());
        goal.setUpdateUserId(context.getOperatorUserId());
        growthGoalMapper.insert(goal);
        return goal;
    }

    @Transactional(rollbackFor = Exception.class)
    public GrowthGoalVO createGrowthGoalResponse(WorkspaceRequestContext context, GrowthGoalCreateForm request) {
        return toGrowthGoalVO(createGrowthGoal(context, request));
    }

    @Transactional(rollbackFor = Exception.class)
    public TbTopicIdea createTopicIdea(WorkspaceRequestContext context, TopicIdeaCreateForm request) {
        requireWorkspaceMember(context);
        requireGrowthGoal(context.getWorkspaceId(), request.getGrowthGoalId());
        requireCommand(context.getWorkspaceId(), request.getCommandId());
        requireContentItem(context.getWorkspaceId(), request.getContentItemId());
        TbTopicIdea idea = new TbTopicIdea();
        idea.setWorkspaceId(context.getWorkspaceId());
        idea.setPlatformAccountId(request.getPlatformAccountId() == null ? context.getActivePlatformAccountId() : request.getPlatformAccountId());
        idea.setGrowthGoalId(request.getGrowthGoalId());
        idea.setSourceType(blankDefault(request.getSourceType(), "manual"));
        idea.setSourceRefId(request.getSourceRefId() == null ? 0L : request.getSourceRefId());
        idea.setTopicType(blankDefault(request.getTopicType(), "general"));
        idea.setTitle(request.getTitle().trim());
        idea.setSummary(blank(request.getSummary()));
        idea.setPlannedContentType(blank(request.getPlannedContentType()));
        idea.setCommandId(request.getCommandId());
        idea.setContentItemId(request.getContentItemId());
        idea.setStatus("candidate");
        idea.setTraceId(blank(context.getTraceId()));
        idea.setMetaJson(normalizeJson(request.getMetaJson(), "metaJson"));
        idea.setCreateUserId(context.getOperatorUserId());
        idea.setUpdateUserId(context.getOperatorUserId());
        topicIdeaMapper.insert(idea);
        return idea;
    }

    @Transactional(rollbackFor = Exception.class)
    public TopicIdeaVO createTopicIdeaResponse(WorkspaceRequestContext context, TopicIdeaCreateForm request) {
        return toTopicIdeaVO(createTopicIdea(context, request));
    }

    @Transactional(rollbackFor = Exception.class)
    public TbTopicScore createTopicScore(WorkspaceRequestContext context, TopicScoreCreateForm request) {
        requireWorkspaceMember(context);
        requireTopicIdea(context.getWorkspaceId(), request.getTopicIdeaId());
        TbTopicScore score = new TbTopicScore();
        score.setWorkspaceId(context.getWorkspaceId());
        score.setTopicIdeaId(request.getTopicIdeaId());
        score.setScoreType(request.getScoreType().trim());
        score.setScoreValue(units(request.getScoreValue()));
        score.setScoreJson(normalizeJson(request.getScoreJson(), "scoreJson"));
        score.setEvidenceJson(normalizeJson(request.getEvidenceJson(), "evidenceJson"));
        score.setStatus("recorded");
        score.setTraceId(blank(context.getTraceId()));
        score.setMetaJson(normalizeJson(request.getMetaJson(), "metaJson"));
        score.setCreateUserId(context.getOperatorUserId());
        score.setUpdateUserId(context.getOperatorUserId());
        topicScoreMapper.insert(score);
        return score;
    }

    @Transactional(rollbackFor = Exception.class)
    public TopicScoreVO createTopicScoreResponse(WorkspaceRequestContext context, TopicScoreCreateForm request) {
        return toTopicScoreVO(createTopicScore(context, request));
    }

    @Transactional(rollbackFor = Exception.class)
    public TbContentCalendarSlot createContentCalendarSlot(WorkspaceRequestContext context, ContentCalendarSlotCreateForm request) {
        requireWorkspaceMember(context);
        requireGrowthGoal(context.getWorkspaceId(), request.getGrowthGoalId());
        requireTopicIdea(context.getWorkspaceId(), request.getTopicIdeaId());
        requireCommand(context.getWorkspaceId(), request.getCommandId());
        requireContentItem(context.getWorkspaceId(), request.getContentItemId());
        TbContentCalendarSlot slot = new TbContentCalendarSlot();
        slot.setWorkspaceId(context.getWorkspaceId());
        slot.setPlatformAccountId(request.getPlatformAccountId() == null ? context.getActivePlatformAccountId() : request.getPlatformAccountId());
        slot.setGrowthGoalId(request.getGrowthGoalId());
        slot.setTopicIdeaId(request.getTopicIdeaId());
        slot.setContentItemId(request.getContentItemId());
        slot.setCommandId(request.getCommandId());
        slot.setSlotDate(request.getSlotDate());
        slot.setSlotTime(blank(request.getSlotTime()));
        slot.setPlannedPublishTime(request.getPlannedPublishTime());
        slot.setContentType(blank(request.getContentType()));
        slot.setTitle(blank(request.getTitle()));
        slot.setStatus("planned");
        slot.setTraceId(blank(context.getTraceId()));
        slot.setMetaJson(normalizeJson(request.getMetaJson(), "metaJson"));
        slot.setCreateUserId(context.getOperatorUserId());
        slot.setUpdateUserId(context.getOperatorUserId());
        contentCalendarSlotMapper.insert(slot);
        return slot;
    }

    @Transactional(rollbackFor = Exception.class)
    public ContentCalendarSlotVO createContentCalendarSlotResponse(WorkspaceRequestContext context, ContentCalendarSlotCreateForm request) {
        return toContentCalendarSlotVO(createContentCalendarSlot(context, request));
    }

    /**
     * 记录定时配置触发形成的内容日历槽位事实。
     *
     * @param context 工作空间上下文
     * @param record  定时槽位记录
     * @return 内容日历槽位
     */
    @Transactional(rollbackFor = Exception.class)
    public TbContentCalendarSlot recordScheduledCalendarSlot(WorkspaceRequestContext context, ScheduledCalendarSlotRecord record) {
        requireWorkspaceMember(context);
        if (record == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        requireCommand(context.getWorkspaceId(), record.getCommandId());
        TbContentCalendarSlot existing = findCalendarSlotByCommand(context.getWorkspaceId(), record.getCommandId());
        TbContentCalendarSlot slot = existing == null ? new TbContentCalendarSlot() : existing;
        slot.setWorkspaceId(context.getWorkspaceId());
        slot.setPlatformAccountId(firstNonNull(record.getPlatformAccountId(), context.getActivePlatformAccountId()));
        slot.setCommandId(record.getCommandId());
        slot.setSlotDate(record.getSlotDate() == null ? LocalDate.now() : record.getSlotDate());
        slot.setSlotTime(blank(record.getSlotTime()));
        slot.setPlannedPublishTime(record.getPlannedPublishTime());
        slot.setContentType(blankDefault(record.getContentType(), "article"));
        slot.setTitle(blankDefault(record.getScheduleName(), defaultScheduledSlotTitle(record.getContentType())));
        slot.setStatus("planned");
        slot.setTraceId(blank(context.getTraceId()));
        slot.setMetaJson(scheduledSlotMetaJson(record));
        slot.setUpdateUserId(context.getOperatorUserId());
        if (existing == null) {
            slot.setCreateUserId(context.getOperatorUserId());
            contentCalendarSlotMapper.insert(slot);
        } else {
            contentCalendarSlotMapper.updateById(slot);
        }
        return slot;
    }

    /**
     * 记录定时配置触发形成的内容日历槽位事实，仅返回槽位 ID，供跨模块调用避免依赖 operation 实体。
     *
     * @param context 工作空间上下文
     * @param record  定时槽位记录
     * @return 内容日历槽位 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public Long recordScheduledCalendarSlotId(WorkspaceRequestContext context, ScheduledCalendarSlotRecord record) {
        TbContentCalendarSlot slot = recordScheduledCalendarSlot(context, record);
        return slot == null ? null : slot.getId();
    }

    /**
     * 从选题创建文章或贴图 Command。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return Command 记录
     */
    @Transactional(rollbackFor = Exception.class)
    public CommandRefDTO createCommandFromTopicIdea(WorkspaceRequestContext context, TopicIdeaCommandCreateForm request) {
        requireWorkspaceMember(context);
        TbTopicIdea idea = requireTopicIdeaRecord(context.getWorkspaceId(), request.getTopicIdeaId());
        String plannedContentType = blankDefault(blank(firstNotBlank(request.getPlannedContentType(), idea.getPlannedContentType())), "article");
        String commandType = commandTypeForPlannedContentType(plannedContentType);
        Long platformAccountId = firstNonNull(request.getPlatformAccountId(), idea.getPlatformAccountId(), context.getActivePlatformAccountId());
        WorkspaceRequestContext commandContext = WorkspaceRequestContext.builder()
                .workspaceId(context.getWorkspaceId())
                .operatorUserId(context.getOperatorUserId())
                .memberRole(context.getMemberRole())
                .activePlatformAccountId(platformAccountId)
                .requestSource(blankDefault(request.getCommandSource(), context.getRequestSource()))
                .traceId(blank(context.getTraceId()))
                .build();

        CommandCreateForm commandRequest = new CommandCreateForm();
        commandRequest.setWorkspaceId(context.getWorkspaceId());
        commandRequest.setActivePlatformAccountId(platformAccountId);
        commandRequest.setCommandType(commandType);
        commandRequest.setCommandSource(blankDefault(request.getCommandSource(), context.getRequestSource()));
        commandRequest.setIdempotencyKey(blankDefault(request.getIdempotencyKey(), "topicIdea:" + idea.getId() + ":" + commandType));
        commandRequest.setRiskLevel(blankDefault(request.getRiskLevel(), "normal"));
        commandRequest.setRequiresConfirmation(Boolean.TRUE.equals(request.getRequiresConfirmation()));
        commandRequest.setRequestJson(topicCommandRequestJson(idea, plannedContentType));
        commandRequest.setPolicySnapshotJson("{}");
        commandRequest.setMetaJson(topicCommandMetaJson(idea, request.getMetaJson()));
        CommandRefDTO command = commandApplicationService.createCommandRef(commandContext, commandRequest);
        linkTopicIdeaCommand(context, idea, command);
        return command;
    }

    @Transactional(rollbackFor = Exception.class)
    public CommandVO createCommandFromTopicIdeaResponse(WorkspaceRequestContext context, TopicIdeaCommandCreateForm request) {
        return toCommandVO(createCommandFromTopicIdea(context, request));
    }

    /**
     * 记录热点文章生成对应的选题来源。
     *
     * @param context       工作空间上下文
     * @param hotspotId     热点 ID
     * @param title         选题标题
     * @param summary       选题摘要
     * @param commandId     关联 Command ID
     * @param contentItemId 关联内容资产 ID
     * @param metaJson      扩展元数据
     * @return 选题记录；缺少热点 ID 时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public TbTopicIdea recordHotspotArticleTopic(
            WorkspaceRequestContext context,
            Long hotspotId,
            String title,
            String summary,
            Long commandId,
            Long contentItemId,
            JsonNode metaJson
    ) {
        if (hotspotId == null) {
            return null;
        }
        requireWorkspaceMember(context);
        requireCommand(context.getWorkspaceId(), commandId);
        requireContentItem(context.getWorkspaceId(), contentItemId);
        TbTopicIdea existing = findHotspotArticleTopic(context.getWorkspaceId(), hotspotId, contentItemId, commandId);
        if (existing != null) {
            return existing;
        }
        TbTopicIdea idea = new TbTopicIdea();
        idea.setWorkspaceId(context.getWorkspaceId());
        idea.setPlatformAccountId(context.getActivePlatformAccountId());
        idea.setGrowthGoalId(null);
        idea.setSourceType("hotspot");
        idea.setSourceRefId(hotspotId);
        idea.setTopicType("wechatArticle");
        idea.setTitle(blankDefault(title, "热点文章选题"));
        idea.setSummary(blank(summary));
        idea.setPlannedContentType("article");
        idea.setCommandId(commandId);
        idea.setContentItemId(contentItemId);
        idea.setStatus("candidate");
        idea.setTraceId(blank(context.getTraceId()));
        idea.setMetaJson(payloadJson(metaJson));
        idea.setCreateUserId(context.getOperatorUserId());
        idea.setUpdateUserId(context.getOperatorUserId());
        topicIdeaMapper.insert(idea);
        return idea;
    }

    /**
     * 记录热点文章生成对应的选题来源，仅返回选题 ID，供跨模块调用避免依赖 operation 实体。
     *
     * @param context       工作空间上下文
     * @param hotspotId     热点 ID
     * @param title         选题标题
     * @param summary       选题摘要
     * @param commandId     关联 Command ID
     * @param contentItemId 关联内容资产 ID
     * @param metaJson      扩展元数据
     * @return 选题 ID；缺少热点 ID 时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public Long recordHotspotArticleTopicId(
            WorkspaceRequestContext context,
            Long hotspotId,
            String title,
            String summary,
            Long commandId,
            Long contentItemId,
            JsonNode metaJson
    ) {
        TbTopicIdea idea = recordHotspotArticleTopic(context, hotspotId, title, summary, commandId, contentItemId, metaJson);
        return idea == null ? null : idea.getId();
    }

    /**
     * 解析复盘、指标和归因链路使用的选题 ID。
     *
     * @param workspaceId          工作空间 ID
     * @param requestedTopicIdeaId 请求显式传入的选题 ID
     * @param contentItemId        用于反推选题的内容资产 ID
     * @return 选题 ID；没有显式选题且无法从内容反推时返回 null
     */
    public Long resolveTopicIdeaId(Long workspaceId, Long requestedTopicIdeaId, Long contentItemId) {
        if (requestedTopicIdeaId != null) {
            return requireTopicIdeaRecord(workspaceId, requestedTopicIdeaId).getId();
        }
        return inferTopicIdeaIdByContentItem(workspaceId, contentItemId);
    }

    /**
     * 根据内容资产反推选题 ID，并兼容公众号贴图关联的原文章内容。
     *
     * @param workspaceId   工作空间 ID
     * @param contentItemId 内容资产 ID
     * @return 选题 ID；未找到时返回 null
     */
    public Long inferTopicIdeaIdByContentItem(Long workspaceId, Long contentItemId) {
        if (workspaceId == null || contentItemId == null) {
            return null;
        }
        TbTopicIdea direct = findTopicIdeaByContentItem(workspaceId, contentItemId);
        if (direct != null) {
            return direct.getId();
        }
        Long sourceContentItemId = contentApplicationService.findArticleStickerCompanionSourceContentItemId(workspaceId, contentItemId);
        if (sourceContentItemId == null) {
            return null;
        }
        TbTopicIdea sourceTopic = findTopicIdeaByContentItem(workspaceId, sourceContentItemId);
        return sourceTopic == null ? null : sourceTopic.getId();
    }

    private TbTopicIdea findHotspotArticleTopic(Long workspaceId, Long hotspotId, Long contentItemId, Long commandId) {
        LambdaQueryWrapper<TbTopicIdea> wrapper = new LambdaQueryWrapper<TbTopicIdea>()
                .eq(TbTopicIdea::getWorkspaceId, workspaceId)
                .eq(TbTopicIdea::getSourceType, "hotspot")
                .eq(TbTopicIdea::getSourceRefId, hotspotId)
                .eq(TbTopicIdea::getPlannedContentType, "article");
        if (contentItemId != null) {
            wrapper.eq(TbTopicIdea::getContentItemId, contentItemId);
        } else if (commandId != null) {
            wrapper.eq(TbTopicIdea::getCommandId, commandId);
        }
        return topicIdeaMapper.selectOne(wrapper.last("limit 1"));
    }

    private TbTopicIdea findTopicIdeaByContentItem(Long workspaceId, Long contentItemId) {
        if (workspaceId == null || contentItemId == null) {
            return null;
        }
        return topicIdeaMapper.selectOne(new LambdaQueryWrapper<TbTopicIdea>()
                .eq(TbTopicIdea::getWorkspaceId, workspaceId)
                .eq(TbTopicIdea::getContentItemId, contentItemId)
                .orderByDesc(TbTopicIdea::getUpdateTime)
                .orderByDesc(TbTopicIdea::getId)
                .last("limit 1"));
    }

    private String payloadJson(JsonNode payload) {
        return payload == null || payload.isNull() || payload.isMissingNode() ? "{}" : payload.toString();
    }

    private GrowthGoalVO toGrowthGoalVO(TbGrowthGoal goal) {
        return GrowthGoalVO.builder()
                .growthGoalId(goal.getId())
                .workspaceId(goal.getWorkspaceId())
                .platformAccountId(goal.getPlatformAccountId())
                .goalType(goal.getGoalType())
                .title(goal.getTitle())
                .description(goal.getDescription())
                .targetMetric(goal.getTargetMetric())
                .targetValue(goal.getTargetValue())
                .currentValue(goal.getCurrentValue())
                .startDate(goal.getStartDate())
                .endDate(goal.getEndDate())
                .status(goal.getStatus())
                .traceId(goal.getTraceId())
                .metaJson(goal.getMetaJson())
                .createTime(goal.getCreateTime())
                .updateTime(goal.getUpdateTime())
                .build();
    }

    private TopicIdeaVO toTopicIdeaVO(TbTopicIdea idea) {
        return TopicIdeaVO.builder()
                .topicIdeaId(idea.getId())
                .workspaceId(idea.getWorkspaceId())
                .platformAccountId(idea.getPlatformAccountId())
                .growthGoalId(idea.getGrowthGoalId())
                .sourceType(idea.getSourceType())
                .sourceRefId(idea.getSourceRefId())
                .topicType(idea.getTopicType())
                .title(idea.getTitle())
                .summary(idea.getSummary())
                .plannedContentType(idea.getPlannedContentType())
                .commandId(idea.getCommandId())
                .contentItemId(idea.getContentItemId())
                .status(idea.getStatus())
                .traceId(idea.getTraceId())
                .metaJson(idea.getMetaJson())
                .createTime(idea.getCreateTime())
                .updateTime(idea.getUpdateTime())
                .build();
    }

    private TopicScoreVO toTopicScoreVO(TbTopicScore score) {
        return TopicScoreVO.builder()
                .topicScoreId(score.getId())
                .workspaceId(score.getWorkspaceId())
                .topicIdeaId(score.getTopicIdeaId())
                .scoreType(score.getScoreType())
                .scoreValue(score.getScoreValue())
                .scoreJson(score.getScoreJson())
                .evidenceJson(score.getEvidenceJson())
                .status(score.getStatus())
                .traceId(score.getTraceId())
                .metaJson(score.getMetaJson())
                .createTime(score.getCreateTime())
                .updateTime(score.getUpdateTime())
                .build();
    }

    private CommandVO toCommandVO(CommandRefDTO command) {
        return CommandVO.builder()
                .commandId(command.commandId())
                .workspaceId(command.workspaceId())
                .operatorUserId(command.operatorUserId())
                .activePlatformAccountId(command.activePlatformAccountId())
                .commandType(command.commandType())
                .commandSource(command.commandSource())
                .idempotencyKey(command.idempotencyKey())
                .status(command.status())
                .riskLevel(command.riskLevel())
                .requiresConfirmation(command.requiresConfirmation())
                .confirmedTime(command.confirmedTime())
                .requestJson(command.requestJson())
                .operatingBriefSnapshotId(command.operatingBriefSnapshotId())
                .policySnapshotJson(command.policySnapshotJson())
                .quotaReservationId(command.quotaReservationId())
                .resultJson(command.resultJson())
                .errorCode(command.errorCode())
                .errorMessage(command.errorMessage())
                .traceId(command.traceId())
                .createTime(command.createTime())
                .updateTime(command.updateTime())
                .build();
    }

    private ContentCalendarSlotVO toContentCalendarSlotVO(TbContentCalendarSlot slot) {
        return ContentCalendarSlotVO.builder()
                .contentCalendarSlotId(slot.getId())
                .workspaceId(slot.getWorkspaceId())
                .platformAccountId(slot.getPlatformAccountId())
                .growthGoalId(slot.getGrowthGoalId())
                .topicIdeaId(slot.getTopicIdeaId())
                .contentItemId(slot.getContentItemId())
                .commandId(slot.getCommandId())
                .slotDate(slot.getSlotDate())
                .slotTime(slot.getSlotTime())
                .plannedPublishTime(slot.getPlannedPublishTime())
                .contentType(slot.getContentType())
                .title(slot.getTitle())
                .status(slot.getStatus())
                .traceId(slot.getTraceId())
                .metaJson(slot.getMetaJson())
                .createTime(slot.getCreateTime())
                .updateTime(slot.getUpdateTime())
                .build();
    }

    private TbContentCalendarSlot findCalendarSlotByCommand(Long workspaceId, Long commandId) {
        if (commandId == null) {
            return null;
        }
        return contentCalendarSlotMapper.selectOne(new LambdaQueryWrapper<TbContentCalendarSlot>()
                .eq(TbContentCalendarSlot::getWorkspaceId, workspaceId)
                .eq(TbContentCalendarSlot::getCommandId, commandId)
                .last("limit 1"));
    }

    private String scheduledSlotMetaJson(ScheduledCalendarSlotRecord record) {
        ObjectNode meta = JsonNodeFactory.instance.objectNode();
        if (record.getMetaJson() != null && record.getMetaJson().isObject()) {
            record.getMetaJson().fields().forEachRemaining(entry -> meta.set(entry.getKey(), entry.getValue()));
        }
        meta.put("source", "schedule");
        meta.put("operation", "schedule.createCalendarSlot");
        meta.put("scheduleId", record.getScheduleId());
        meta.put("scheduleType", blank(record.getScheduleType()));
        meta.put("scheduleName", blank(record.getScheduleName()));
        meta.put("triggerKey", blank(record.getTriggerKey()));
        meta.put("taskId", record.getTaskId());
        meta.put("commandId", record.getCommandId());
        meta.put("preAuthorizedBySchedule", true);
        return meta.toString();
    }

    private String defaultScheduledSlotTitle(String contentType) {
        String type = blankDefault(contentType, "article");
        return "stickerPost".equals(type) ? "计划公众号贴图" : "计划内容";
    }

    private void requireWorkspaceMember(WorkspaceRequestContext context) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (!workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
    }

    private void requireGrowthGoal(Long workspaceId, Long growthGoalId) {
        if (growthGoalId == null) {
            return;
        }
        TbGrowthGoal goal = growthGoalMapper.selectOne(new LambdaQueryWrapper<TbGrowthGoal>()
                .eq(TbGrowthGoal::getWorkspaceId, workspaceId)
                .eq(TbGrowthGoal::getId, growthGoalId)
                .last("limit 1"));
        if (goal == null) {
            throw new BusinessException(Code.OPERATION_RECORD_NOT_FOUND);
        }
    }

    private void requireTopicIdea(Long workspaceId, Long topicIdeaId) {
        requireTopicIdeaRecord(workspaceId, topicIdeaId);
    }

    private TbTopicIdea requireTopicIdeaRecord(Long workspaceId, Long topicIdeaId) {
        if (topicIdeaId == null) {
            return null;
        }
        TbTopicIdea idea = topicIdeaMapper.selectOne(new LambdaQueryWrapper<TbTopicIdea>()
                .eq(TbTopicIdea::getWorkspaceId, workspaceId)
                .eq(TbTopicIdea::getId, topicIdeaId)
                .last("limit 1"));
        if (idea == null) {
            throw new BusinessException(Code.OPERATION_RECORD_NOT_FOUND);
        }
        return idea;
    }

    private void requireContentItem(Long workspaceId, Long contentItemId) {
        if (contentItemId == null) {
            return;
        }
        contentApplicationService.requireContentItemOwnedByWorkspace(workspaceId, contentItemId);
    }

    private void requireCommand(Long workspaceId, Long commandId) {
        if (commandId != null) {
            commandApplicationService.requireCommandRef(workspaceId, commandId);
        }
    }

    private String normalizeJson(String value, String fieldName) {
        String text = blankDefault(value, "{}");
        try {
            OBJECT_MAPPER.readTree(text);
            return text;
        } catch (Exception ex) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private String topicCommandRequestJson(TbTopicIdea idea, String plannedContentType) {
        ObjectNode requestJson = JsonNodeFactory.instance.objectNode();
        requestJson.put("topicIdeaId", idea.getId());
        requestJson.put("growthGoalId", idea.getGrowthGoalId());
        requestJson.put("sourceType", blank(idea.getSourceType()));
        requestJson.put("sourceRefId", idea.getSourceRefId());
        requestJson.put("topicType", blank(idea.getTopicType()));
        requestJson.put("plannedContentType", blank(plannedContentType));
        requestJson.put("title", blank(idea.getTitle()));
        requestJson.put("summary", blank(idea.getSummary()));
        requestJson.put("contentItemId", idea.getContentItemId());
        if ("hotspot".equals(blank(idea.getSourceType())) && idea.getSourceRefId() != null) {
            requestJson.put("hotspotId", idea.getSourceRefId());
            requestJson.put("hotspotTitle", blank(idea.getTitle()));
        }
        return requestJson.toString();
    }

    private String topicCommandMetaJson(TbTopicIdea idea, String requestMetaJson) {
        ObjectNode meta = normalizeObjectNode(requestMetaJson, "metaJson");
        meta.put("source", "topicIdea");
        meta.put("topicIdeaId", idea.getId());
        meta.put("operation", "topicIdea.createCommand");
        if (!blank(idea.getMetaJson()).isBlank()) {
            meta.put("topicMetaJson", idea.getMetaJson());
        }
        return meta.toString();
    }

    private ObjectNode normalizeObjectNode(String value, String fieldName) {
        String text = blankDefault(value, "{}");
        try {
            JsonNode parsed = OBJECT_MAPPER.readTree(text);
            if (parsed != null && parsed.isObject()) {
                return (ObjectNode) parsed;
            }
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        } catch (Exception ex) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private String commandTypeForPlannedContentType(String plannedContentType) {
        String value = blankDefault(plannedContentType, "article");
        return switch (value) {
            case "article", "wechatArticle" -> "content.generate_article";
            case "stickerPost", "sticker_post", "wechatStickerPost" -> "content.generate_sticker_post";
            default -> throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        };
    }

    private void linkTopicIdeaCommand(WorkspaceRequestContext context, TbTopicIdea idea, CommandRefDTO command) {
        if (idea == null || idea.getId() == null || command == null || command.commandId() == null) {
            return;
        }
        TbTopicIdea update = new TbTopicIdea();
        update.setId(idea.getId());
        update.setCommandId(command.commandId());
        update.setUpdateUserId(context.getOperatorUserId());
        update.setUpdateTime(LocalDateTime.now());
        topicIdeaMapper.updateById(update);
    }

    private Object firstNotBlank(Object... values) {
        for (Object value : values) {
            if (!blank(value).isBlank()) {
                return value;
            }
        }
        return "";
    }

    @SafeVarargs
    private <T> T firstNonNull(T... values) {
        for (T value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private BigDecimal units(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String blankDefault(String value, String defaultValue) {
        String text = blank(value);
        return text.isBlank() ? defaultValue : text;
    }

    private String blank(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
