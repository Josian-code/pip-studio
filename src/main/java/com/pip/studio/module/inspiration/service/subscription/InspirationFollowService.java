package com.pip.studio.module.inspiration.service.subscription;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotCollectTriggerTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.model.form.InspirationSavedItemForm;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.entity.TbInspirationUserFollow;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationLatestCursorRow;
import com.pip.studio.module.inspiration.model.dto.InspirationUnreadCountRow;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCancelForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCreateForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowReadAllForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowReadForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowUpdateForm;
import com.pip.studio.module.inspiration.model.form.InspirationSubscriptionSettingsForm;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotRefreshOrchestrationService;
import com.pip.studio.module.inspiration.service.content.InspirationAssetUrlService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.regex.Pattern;

/**
 * 灵感关注服务，统一管理热榜平台、热榜渠道和订阅频道关注状态。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InspirationFollowService {

    // 有效关注状态值。
    private static final String STATUS_ACTIVE = "active";
    // 已取消关注状态值。
    private static final String STATUS_INACTIVE = "inactive";
    // 热榜收藏场景值。
    private static final String SCENE_HOTLIST = "hotlist";
    // RSS 订阅场景值。
    private static final String SCENE_SUBSCRIPTION = "subscription";
    // 平台关注目标类型。
    private static final String TARGET_PLATFORM = "platform";
    // 渠道关注目标类型。
    private static final String TARGET_CHANNEL = "channel";
    // 非批量订阅的激活计划占位值。
    private static final String ACTIVATION_PLAN_NONE = "none";
    // 激活计划 ID 只允许稳定、可索引且可安全写入日志的字符。
    private static final Pattern ACTIVATION_PLAN_ID_PATTERN = Pattern.compile("[A-Za-z0-9_-]{8,64}");
    // 用户订阅后可以选择的灵感分类。
    private static final Set<String> SUBSCRIPTION_TYPES = Set.of(
            "article",
            "social",
            "image",
            "video",
            "audio"
    );

    private final TbInspirationUserFollowMapper followMapper;
    private final TbInspirationPlatformMapper platformMapper;
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationChannelItemMapper channelItemMapper;
    private final WorkspaceService workspaceService;
    private final HotspotRefreshOrchestrationService refreshOrchestrationService;
    private InspirationAssetUrlService assetUrlService;
    private Clock clock = Clock.systemUTC();

    /**
     * 注入统一 UTC 时钟，保证关注状态和首次订阅激活时间与采集调度一致。
     */
    @Autowired(required = false)
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Autowired(required = false)
    public void setAssetUrlService(InspirationAssetUrlService assetUrlService) {
        this.assetUrlService = assetUrlService;
    }

    /**
     * 查询当前用户关注菜单。
     */
    public List<InspirationFollowVO> list(
            WorkspaceRequestContext context,
            String followScene,
            String inspirationType
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        String safeScene = normalizeOptionalScene(followScene);
        String safeType = normalizeOptionalType(inspirationType);
        List<TbInspirationUserFollow> follows = followMapper.selectList(
                new LambdaQueryWrapper<TbInspirationUserFollow>()
                        .eq(TbInspirationUserFollow::getWorkspaceId, safeContext.getWorkspaceId())
                        .eq(TbInspirationUserFollow::getUserId, safeContext.getOperatorUserId())
                        .eq(TbInspirationUserFollow::getFollowStatus, STATUS_ACTIVE)
                        .eq(!safeScene.isBlank(), TbInspirationUserFollow::getFollowScene, safeScene)
                        .eq(!safeType.isBlank(), TbInspirationUserFollow::getInspirationType, safeType)
                        .orderByDesc(TbInspirationUserFollow::getPinned)
                        .orderByAsc(TbInspirationUserFollow::getSortWeight)
                        .orderByAsc(TbInspirationUserFollow::getId)
        );
        if (follows.isEmpty()) {
            return List.of();
        }

        Set<Long> platformIds = follows.stream()
                .filter(item -> TARGET_PLATFORM.equals(item.getTargetType()))
                .map(TbInspirationUserFollow::getTargetId)
                .collect(Collectors.toSet());
        Set<Long> channelIds = follows.stream()
                .filter(item -> TARGET_CHANNEL.equals(item.getTargetType()))
                .map(TbInspirationUserFollow::getTargetId)
                .collect(Collectors.toSet());
        Map<Long, TbInspirationPlatform> platforms = rowsById(
                platformIds.isEmpty() ? List.of() : platformMapper.selectBatchIds(platformIds)
        );
        Map<Long, TbInspirationChannel> channels = rowsById(
                channelIds.isEmpty() ? List.of() : channelMapper.selectBatchIds(channelIds)
        );
        Set<Long> channelPlatformIds = channels.values().stream()
                .map(TbInspirationChannel::getPlatformId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        if (!channelPlatformIds.isEmpty()) {
            platforms.putAll(rowsById(platformMapper.selectBatchIds(channelPlatformIds)));
        }
        Map<Long, Long> unreadCounts = followMapper.listUnreadCounts(
                        safeContext.getWorkspaceId(),
                        safeContext.getOperatorUserId()
                ).stream()
                .collect(Collectors.toMap(
                        InspirationUnreadCountRow::getChannelId,
                        row -> row.getUnreadCount() == null ? 0L : row.getUnreadCount(),
                        Long::max,
                        LinkedHashMap::new
                ));

        List<InspirationFollowVO> result = new ArrayList<>();
        for (TbInspirationUserFollow follow : follows) {
            InspirationFollowVO item = toVO(follow, platforms, channels, unreadCounts);
            if (item == null) {
                continue;
            }
            result.add(item);
        }
        return result;
    }

    /**
     * 创建或重新激活关注关系。
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationFollowVO create(WorkspaceRequestContext context, InspirationFollowCreateForm form) {
        WorkspaceRequestContext safeContext = requireContext(context);
        if (form == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        form.validateSettings();
        String targetType = clean(form == null ? "" : form.getTargetType());
        Long targetId = form == null ? null : form.getTargetId();
        if (!List.of(TARGET_PLATFORM, TARGET_CHANNEL).contains(targetType) || targetId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String requestedScene = normalizeOptionalScene(form == null ? "" : form.getFollowScene());
        Target target = requireTarget(safeContext, targetType, targetId, requestedScene);
        String inspirationType = SCENE_HOTLIST.equals(target.followScene())
                ? SCENE_HOTLIST
                : requireSubscriptionType(form == null ? "" : form.getInspirationType());
        String activationPlanId = activationPlanId(
                target.followScene(),
                form == null ? "" : form.getActivationPlanId()
        );
        followMapper.lockFollowTarget(followLockKey(target.followScene(), targetType, targetId));
        long activeWorkspaceCountBefore = target.channel() == null
                || !SCENE_SUBSCRIPTION.equals(target.followScene())
                ? 0L
                : value(followMapper.countActiveSubscriptionWorkspaces(targetId));
        TbInspirationUserFollow follow = findFollow(
                safeContext.getWorkspaceId(),
                safeContext.getOperatorUserId(),
                target.followScene(),
                targetType,
                targetId
        );
        LocalDateTime now = utcNow();
        boolean activatedNow = false;
        if (follow == null) {
            follow = new TbInspirationUserFollow();
            follow.setWorkspaceId(safeContext.getWorkspaceId());
            follow.setUserId(safeContext.getOperatorUserId());
            follow.setFollowScene(target.followScene());
            follow.setTargetType(targetType);
            follow.setTargetId(targetId);
            follow.setInspirationType(inspirationType);
            follow.setFollowStatus(STATUS_ACTIVE);
            follow.setActivationPlanId(activationPlanId);
            follow.setFollowedTime(now);
            follow.setUnfollowedTime(null);
            follow.setPinned(false);
            follow.setSortWeight(0);
            follow.setLastReadChannelItemId(null);
            follow.setLastReadFeedTime(null);
            follow.setCustomTitle("");
            follow.setCategory("");
            follow.setIsPrivate(false);
            follow.setHideFromTimeline(false);
            applySettings(follow, form);
            followMapper.insert(follow);
            activatedNow = true;
        } else if (!STATUS_ACTIVE.equals(follow.getFollowStatus())) {
            follow.setFollowScene(target.followScene());
            follow.setInspirationType(inspirationType);
            follow.setFollowStatus(STATUS_ACTIVE);
            follow.setActivationPlanId(activationPlanId);
            follow.setFollowedTime(now);
            follow.setUnfollowedTime(null);
            follow.setLastReadChannelItemId(null);
            follow.setLastReadFeedTime(null);
            follow.setUpdateTime(now);
            applySettings(follow, form);
            followMapper.updateById(follow);
            activatedNow = true;
        } else if (!inspirationType.equals(clean(follow.getInspirationType()))
                || !ACTIVATION_PLAN_NONE.equals(activationPlanId)
                && !activationPlanId.equals(clean(follow.getActivationPlanId()))
                || form.getCustomTitle() != null || form.getCategory() != null
                || form.getIsPrivate() != null || form.getHideFromTimeline() != null) {
            follow.setInspirationType(inspirationType);
            if (!ACTIVATION_PLAN_NONE.equals(activationPlanId)) {
                follow.setActivationPlanId(activationPlanId);
            }
            follow.setUpdateTime(now);
            applySettings(follow, form);
            followMapper.updateById(follow);
        }

        boolean firstSubscriptionActivation = activatedNow
                && target.channel() != null
                && SCENE_SUBSCRIPTION.equals(target.followScene())
                && activeWorkspaceCountBefore == 0L;
        if (firstSubscriptionActivation) {
            channelMapper.markSubscriptionActivationPending(
                    target.channel().getId(),
                    now,
                    HotspotCollectTriggerTypeEnum.FIRST_FOLLOW.getValue()
            );
        }
        InspirationFollowVO result = toVO(
                followMapper.selectById(follow.getId()),
                target.platform() == null ? Map.of() : Map.of(target.platform().getId(), target.platform()),
                target.channel() == null ? Map.of() : Map.of(target.channel().getId(), target.channel()),
                Map.of()
        );
        if (firstSubscriptionActivation && ACTIVATION_PLAN_NONE.equals(activationPlanId)) {
            submitSubscriptionCollectionAfterCommit(
                    safeContext,
                    target.channel(),
                    follow.getId()
            );
        }
        return result;
    }

    /**
     * 更新置顶和排序。
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationFollowVO update(WorkspaceRequestContext context, InspirationFollowUpdateForm form) {
        WorkspaceRequestContext safeContext = requireContext(context);
        if (form == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        form.validateSettings();
        TbInspirationUserFollow follow = requireOwnedFollow(
                safeContext,
                form == null ? null : form.getFollowId(),
                true
        );
        if (form.getPinned() != null) {
            follow.setPinned(form.getPinned());
        }
        if (form.getSortWeight() != null) {
            follow.setSortWeight(Math.max(0, form.getSortWeight()));
        }
        String requestedType = clean(form.getInspirationType());
        if (!requestedType.isBlank()) {
            if (!SCENE_SUBSCRIPTION.equals(follow.getFollowScene())) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            follow.setInspirationType(requireSubscriptionType(requestedType));
        }
        applySettings(follow, form);
        follow.setUpdateTime(utcNow());
        followMapper.updateById(follow);
        return resolveVO(followMapper.selectById(follow.getId()));
    }

    private void applySettings(TbInspirationUserFollow follow,
            InspirationSubscriptionSettingsForm settings) {
        if (!SCENE_SUBSCRIPTION.equals(follow.getFollowScene())) return;
        if (settings.getCustomTitle() != null) follow.setCustomTitle(clean(settings.getCustomTitle()));
        if (settings.getCategory() != null) follow.setCategory(clean(settings.getCategory()));
        if (settings.getIsPrivate() != null) follow.setIsPrivate(settings.getIsPrivate());
        if (settings.getHideFromTimeline() != null) follow.setHideFromTimeline(settings.getHideFromTimeline());
    }

    /**
     * 取消关注，不删除渠道和渠道事实。
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationFollowVO cancel(WorkspaceRequestContext context, InspirationFollowCancelForm form) {
        WorkspaceRequestContext safeContext = requireContext(context);
        TbInspirationUserFollow follow = requireOwnedFollow(
                safeContext,
                form == null ? null : form.getFollowId(),
                false
        );
        followMapper.lockFollowTarget(followLockKey(
                follow.getFollowScene(),
                follow.getTargetType(),
                follow.getTargetId()
        ));
        if (!STATUS_INACTIVE.equals(follow.getFollowStatus())) {
            LocalDateTime now = utcNow();
            follow.setFollowStatus(STATUS_INACTIVE);
            follow.setUnfollowedTime(now);
            follow.setPinned(false);
            follow.setUpdateTime(now);
            followMapper.updateById(follow);
        }
        if (SCENE_SUBSCRIPTION.equals(follow.getFollowScene())
                && TARGET_CHANNEL.equals(follow.getTargetType())
                && value(followMapper.countActiveSubscriptionWorkspaces(follow.getTargetId())) == 0L) {
            TbInspirationChannel channel = channelMapper.selectById(follow.getTargetId());
            if (channel != null) {
                channelMapper.markSubscriptionActivationCancelled(
                        channel.getId(),
                        "no_active_followers"
                );
                cancelQueuedCollectionAfterCommit(channel);
            }
        }
        return resolveVO(followMapper.selectById(follow.getId()));
    }

    /**
     * 单条阅读只影响本人的指定条目。
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationFollowVO read(WorkspaceRequestContext context, InspirationFollowReadForm form) {
        WorkspaceRequestContext safeContext = requireContext(context);
        Long channelId = form == null ? null : form.getChannelId();
        Long itemId = form == null ? null : form.getChannelItemId();
        if (channelId == null || itemId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbInspirationUserFollow follow = requireSubscriptionFollow(safeContext, channelId);
        requireReadableSubscriptionChannel(safeContext, channelId);
        if (channelItemMapper.setReadState(safeContext.getWorkspaceId(), safeContext.getOperatorUserId(),
                channelId, List.of(itemId), form.isUnread()) != 1) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        return resolveVO(follow);
    }

    /** 已保存的资料在退订后仍可整理，但不能据此读取原来的内容。 */
    @Transactional(rollbackFor = Exception.class)
    public void saveItem(WorkspaceRequestContext context, InspirationSavedItemForm form) {
        WorkspaceRequestContext member = requireContext(context);
        if (form == null || form.getItemId() == null || form.getChannelId() == null
                || (form.getStarred() == null && form.getReadLater() == null && form.getNote() == null)
                || (form.getNote() != null && form.getNote().length() > 1000)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (form.getNote() != null) form.setNote(form.getNote().strip());
        Long workspaceId = member.getWorkspaceId();
        Long userId = member.getOperatorUserId();
        if (channelItemMapper.updateSavedItem(workspaceId, userId, form) == 0
                && channelItemMapper.saveItem(workspaceId, userId, form) == 0) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
    }

    /**
     * 分频道推进全部已读游标。
     */
    @Transactional(rollbackFor = Exception.class)
    public List<InspirationFollowVO> readAll(
            WorkspaceRequestContext context,
            InspirationFollowReadAllForm form
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        Long channelId = form == null ? null : form.getChannelId();
        if (channelId != null) {
            requireSubscriptionFollow(safeContext, channelId);
            requireReadableSubscriptionChannel(safeContext, channelId);
        }
        if (form != null && form.getItemIds() != null) {
            List<Long> ids = form.getItemIds();
            if (ids.isEmpty() || ids.size() > 500 || ids.stream().anyMatch(Objects::isNull)) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            channelItemMapper.setReadState(safeContext.getWorkspaceId(), safeContext.getOperatorUserId(),
                    channelId, ids, false);
            return list(safeContext, SCENE_SUBSCRIPTION, "");
        }
        Map<Long, InspirationLatestCursorRow> latestByChannel = channelItemMapper.listLatestSubscriptionCursors(
                        safeContext.getWorkspaceId(),
                        safeContext.getOperatorUserId(),
                        channelId
                ).stream()
                .collect(Collectors.toMap(
                        InspirationLatestCursorRow::getChannelId,
                        Function.identity(),
                        (left, right) -> left
                ));
        List<TbInspirationUserFollow> follows = followMapper.selectList(
                new LambdaQueryWrapper<TbInspirationUserFollow>()
                        .eq(TbInspirationUserFollow::getWorkspaceId, safeContext.getWorkspaceId())
                        .eq(TbInspirationUserFollow::getUserId, safeContext.getOperatorUserId())
                        .eq(TbInspirationUserFollow::getFollowScene, SCENE_SUBSCRIPTION)
                        .eq(TbInspirationUserFollow::getTargetType, TARGET_CHANNEL)
                        .eq(TbInspirationUserFollow::getFollowStatus, STATUS_ACTIVE)
                        .eq(channelId != null, TbInspirationUserFollow::getTargetId, channelId)
        );
        LocalDateTime now = utcNow();
        for (TbInspirationUserFollow follow : follows) {
            InspirationLatestCursorRow latest = latestByChannel.get(follow.getTargetId());
            if (latest == null || latest.getFeedTime() == null || latest.getChannelItemId() == null) {
                continue;
            }
            channelItemMapper.clearReadOverrides(safeContext.getWorkspaceId(),
                    safeContext.getOperatorUserId(), follow.getTargetId());
            if (!cursorAfter(
                    latest.getFeedTime(),
                    latest.getChannelItemId(),
                    follow.getLastReadFeedTime(),
                    follow.getLastReadChannelItemId()
            )) {
                continue;
            }
            follow.setLastReadFeedTime(latest.getFeedTime());
            follow.setLastReadChannelItemId(latest.getChannelItemId());
            follow.setUpdateTime(now);
            followMapper.updateById(follow);
        }
        return list(safeContext, SCENE_SUBSCRIPTION, "");
    }

    private Target requireTarget(
            WorkspaceRequestContext context,
            String targetType,
            Long targetId,
            String requestedScene
    ) {
        if (TARGET_PLATFORM.equals(targetType)) {
            if (!requestedScene.isBlank() && !SCENE_HOTLIST.equals(requestedScene)) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            TbInspirationPlatform platform = platformMapper.selectById(targetId);
            if (platform == null || !Boolean.TRUE.equals(platform.getCatalogVisible())) {
                throw new BusinessException(Code.RESOURCE_NOT_FOUND);
            }
            return new Target(SCENE_HOTLIST, platform, null);
        }
        TbInspirationChannel channel = channelMapper.selectById(targetId);
        if (channel == null
                || !"executable_channel".equals(clean(channel.getEntryType()))) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        if ("workspace".equals(clean(channel.getSourceScope()))
                && !context.getWorkspaceId().equals(channel.getWorkspaceId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        String scene = requestedScene;
        if (scene.isBlank()) {
            boolean hotlistEnabled = Boolean.TRUE.equals(channel.getHotlistEnabled());
            boolean subscriptionEnabled = Boolean.TRUE.equals(channel.getSubscriptionEnabled());
            if (hotlistEnabled == subscriptionEnabled) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            scene = hotlistEnabled ? SCENE_HOTLIST : SCENE_SUBSCRIPTION;
        }
        if (SCENE_HOTLIST.equals(scene)) {
            if (!Boolean.TRUE.equals(channel.getHotlistEnabled())) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            if (!STATUS_ACTIVE.equals(clean(channel.getLifecycleStatus()))
                    || !Boolean.TRUE.equals(channel.getFollowable())
                    || !"allowed".equals(clean(channel.getComplianceStatus()))) {
                throw new BusinessException(Code.RESOURCE_NOT_FOUND);
            }
        }
        if (SCENE_SUBSCRIPTION.equals(scene)
                && (!Boolean.TRUE.equals(channel.getSubscriptionEnabled())
                || !"executable_channel".equals(clean(channel.getEntryType())))) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (SCENE_SUBSCRIPTION.equals(scene)
                && !InspirationSubscriptionAvailabilityPolicy.evaluate(channel).available()) {
            throw new BusinessException(
                    Code.PARAM_VERIFY_FAILED,
                    InspirationSubscriptionAvailabilityPolicy.MAINTENANCE_MESSAGE
            );
        }
        TbInspirationPlatform platform = channel.getPlatformId() == null
                ? null
                : platformMapper.selectById(channel.getPlatformId());
        return new Target(scene, platform, channel);
    }

    private TbInspirationUserFollow requireOwnedFollow(
            WorkspaceRequestContext context,
            Long followId,
            boolean requireActive
    ) {
        if (followId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbInspirationUserFollow follow = followMapper.selectOne(
                new LambdaQueryWrapper<TbInspirationUserFollow>()
                        .eq(TbInspirationUserFollow::getId, followId)
                        .eq(TbInspirationUserFollow::getWorkspaceId, context.getWorkspaceId())
                        .eq(TbInspirationUserFollow::getUserId, context.getOperatorUserId())
                        .eq(requireActive, TbInspirationUserFollow::getFollowStatus, STATUS_ACTIVE)
                        .last("limit 1")
        );
        if (follow == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        return follow;
    }

    private TbInspirationUserFollow requireSubscriptionFollow(WorkspaceRequestContext context, Long channelId) {
        TbInspirationUserFollow follow = followMapper.selectOne(
                new LambdaQueryWrapper<TbInspirationUserFollow>()
                        .eq(TbInspirationUserFollow::getWorkspaceId, context.getWorkspaceId())
                        .eq(TbInspirationUserFollow::getUserId, context.getOperatorUserId())
                        .eq(TbInspirationUserFollow::getFollowScene, SCENE_SUBSCRIPTION)
                        .eq(TbInspirationUserFollow::getTargetType, TARGET_CHANNEL)
                        .eq(TbInspirationUserFollow::getTargetId, channelId)
                        .eq(TbInspirationUserFollow::getFollowStatus, STATUS_ACTIVE)
                        .last("limit 1")
        );
        if (follow == null) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return follow;
    }

    private TbInspirationChannel requireReadableSubscriptionChannel(
            WorkspaceRequestContext context,
            Long channelId
    ) {
        TbInspirationChannel channel = channelMapper.selectById(channelId);
        if (channel == null
                || !Boolean.TRUE.equals(channel.getSubscriptionEnabled())
                || !InspirationChannelStatePolicy.evaluate(channel).existingUserReadable()) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        String sourceScope = clean(channel.getSourceScope());
        if ("system".equals(sourceScope) && channel.getWorkspaceId() == null) {
            return channel;
        }
        if ("workspace".equals(sourceScope)
                && Objects.equals(context.getWorkspaceId(), channel.getWorkspaceId())) {
            return channel;
        }
        throw new BusinessException(Code.RESOURCE_NOT_FOUND);
    }

    private TbInspirationUserFollow findFollow(
            Long workspaceId,
            Long userId,
            String followScene,
            String targetType,
            Long targetId
    ) {
        return followMapper.selectOne(
                new LambdaQueryWrapper<TbInspirationUserFollow>()
                        .eq(TbInspirationUserFollow::getWorkspaceId, workspaceId)
                        .eq(TbInspirationUserFollow::getUserId, userId)
                        .eq(TbInspirationUserFollow::getFollowScene, followScene)
                        .eq(TbInspirationUserFollow::getTargetType, targetType)
                        .eq(TbInspirationUserFollow::getTargetId, targetId)
                        .last("limit 1")
        );
    }

    private void cancelQueuedCollectionAfterCommit(TbInspirationChannel channel) {
        Runnable cancelAction = () -> {
            try {
                refreshOrchestrationService.cancelQueuedSourceRefreshJobs(channel.getChannelKey());
            } catch (Exception ex) {
                log.warn("取消无订阅频道的排队采集任务失败，等待队列状态校验兜底，channelId={}", channel.getId(), ex);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cancelAction.run();
                }
            });
            return;
        }
        cancelAction.run();
    }

    private void submitSubscriptionCollectionAfterCommit(
            WorkspaceRequestContext context,
            TbInspirationChannel channel,
            Long followId
    ) {
        Runnable submitAction = () -> {
            try {
                WorkspaceRequestContext refreshContext = context.toBuilder()
                        .requestSource(HotspotCollectTriggerTypeEnum.FIRST_FOLLOW.getValue())
                        .traceId("first-follow:"
                                + channel.getId()
                                + ":"
                                + followId
                                + ":"
                                + UUID.randomUUID())
                        .build();
                refreshOrchestrationService.submitSourceRefreshJob(
                        refreshContext,
                        channel.getChannelKey()
                );
            } catch (Exception ex) {
                log.warn(
                        "订阅已生效，但立即提交首次采集任务失败，等待到期调度兜底，channelId={}, followId={}",
                        channel.getId(),
                        followId,
                        ex
                );
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    submitAction.run();
                }
            });
            return;
        }
        submitAction.run();
    }

    private InspirationFollowVO resolveVO(TbInspirationUserFollow follow) {
        if (follow == null) {
            return null;
        }
        TbInspirationPlatform platform = TARGET_PLATFORM.equals(follow.getTargetType())
                ? platformMapper.selectById(follow.getTargetId())
                : null;
        TbInspirationChannel channel = TARGET_CHANNEL.equals(follow.getTargetType())
                ? channelMapper.selectById(follow.getTargetId())
                : null;
        if (platform == null && channel != null && channel.getPlatformId() != null) {
            platform = platformMapper.selectById(channel.getPlatformId());
        }
        Map<Long, Long> unread = Map.of();
        if (SCENE_SUBSCRIPTION.equals(follow.getFollowScene())) {
            unread = followMapper.listUnreadCounts(follow.getWorkspaceId(), follow.getUserId()).stream()
                    .collect(Collectors.toMap(
                            InspirationUnreadCountRow::getChannelId,
                            row -> row.getUnreadCount() == null ? 0L : row.getUnreadCount(),
                            Long::max
                    ));
        }
        return toVO(
                follow,
                platform == null ? Map.of() : Map.of(platform.getId(), platform),
                channel == null ? Map.of() : Map.of(channel.getId(), channel),
                unread
        );
    }

    private InspirationFollowVO toVO(
            TbInspirationUserFollow follow,
            Map<Long, TbInspirationPlatform> platforms,
            Map<Long, TbInspirationChannel> channels,
            Map<Long, Long> unreadCounts
    ) {
        if (follow == null) {
            return null;
        }
        if (TARGET_PLATFORM.equals(follow.getTargetType())) {
            TbInspirationPlatform platform = platforms.get(follow.getTargetId());
            if (platform == null) {
                return null;
            }
            return InspirationFollowVO.builder()
                    .followId(follow.getId())
                    .followScene(follow.getFollowScene())
                    .targetType(follow.getTargetType())
                    .targetId(follow.getTargetId())
                    .platformId(platform.getId())
                    .key(platform.getPlatformKey())
                    .name(platform.getPlatformName())
                    .description("")
                    .iconSourceUrl(mediaUrl(platform.getLogoSourceUrl(), platform.getLogoStorageKey()))
                    .iconStorageKey(platform.getLogoStorageKey())
                    .platformKey(platform.getPlatformKey())
                    .platformName(platform.getPlatformName())
                    .platformLogoSourceUrl(mediaUrl(platform.getLogoSourceUrl(), platform.getLogoStorageKey()))
                    .platformLogoStorageKey(platform.getLogoStorageKey())
                    .inspirationType(clean(follow.getInspirationType()))
                    .sourceScope("system")
                    .customSource(false)
                    .pinned(Boolean.TRUE.equals(follow.getPinned()))
                    .sortWeight(follow.getSortWeight() == null ? 0 : follow.getSortWeight())
                    .unreadCount(0L)
                    .followedTime(follow.getFollowedTime())
                    .build();
        }
        TbInspirationChannel channel = channels.get(follow.getTargetId());
        if (channel == null) {
            return null;
        }
        TbInspirationPlatform platform = channel.getPlatformId() == null
                ? null
                : platforms.get(channel.getPlatformId());
        return InspirationFollowVO.builder()
                .followId(follow.getId())
                .followScene(follow.getFollowScene())
                .targetType(follow.getTargetType())
                .targetId(follow.getTargetId())
                .platformId(channel.getPlatformId())
                .channelId(channel.getId())
                .key(channel.getChannelKey())
                .name(firstNotBlank(follow.getCustomTitle(), channel.getChannelName()))
                .customTitle(clean(follow.getCustomTitle()))
                .category(clean(follow.getCategory()))
                .isPrivate(Boolean.TRUE.equals(follow.getIsPrivate()))
                .hideFromTimeline(Boolean.TRUE.equals(follow.getHideFromTimeline()))
                .sourceKind(channel.getSourceKind())
                .sourceUrl(subscriptionSourceUrl(channel))
                .description(clean(channel.getChannelDescription()))
                .iconSourceUrl(channelIconUrl(channel, platform))
                .iconStorageKey(firstNotBlank(channel.getIconStorageKey(), platform == null ? "" : platform.getLogoStorageKey()))
                .platformKey(platform == null ? "" : clean(platform.getPlatformKey()))
                .platformName(platform == null ? "" : clean(platform.getPlatformName()))
                .platformLogoSourceUrl(mediaUrl(
                        platform == null ? "" : platform.getLogoSourceUrl(),
                        platform == null ? "" : platform.getLogoStorageKey()
                ))
                .platformLogoStorageKey(platform == null ? "" : clean(platform.getLogoStorageKey()))
                .inspirationType(clean(follow.getInspirationType()))
                .sourceScope(clean(channel.getSourceScope()))
                .customSource(JsonPayloads.parseJson(channel.getMetaJson()).path("customRss").asBoolean(false))
                .pinned(Boolean.TRUE.equals(follow.getPinned()))
                .sortWeight(follow.getSortWeight() == null ? 0 : follow.getSortWeight())
                .unreadCount(unreadCounts.getOrDefault(channel.getId(), 0L))
                .followedTime(follow.getFollowedTime())
                .build();
    }

    private String subscriptionSourceUrl(TbInspirationChannel channel) {
        if (!clean(channel.getSourceUrl()).isBlank()) return channel.getSourceUrl();
        JsonNode config = JsonPayloads.parseJson(channel.getConfigJson());
        String direct = firstNotBlank(config.path("feedUrl").asText(""), config.path("rssUrl").asText(""),
                config.path("feed_url").asText(""));
        if (!direct.isBlank()) return direct;
        String provider = config.path("providerType").asText("");
        String route = firstNotBlank(config.path("route").asText(""), config.path("routeTemplate").asText(""));
        return "rsshub".equals(provider) && !route.isBlank() ? "rsshub://" + route.replaceAll("^/+", "") : "";
    }

    private String channelIconUrl(TbInspirationChannel channel, TbInspirationPlatform platform) {
        String channelSourceUrl = clean(channel == null ? "" : channel.getIconSourceUrl());
        String channelStorageKey = clean(channel == null ? "" : channel.getIconStorageKey());
        if (!channelSourceUrl.isBlank() || !channelStorageKey.isBlank()) {
            return mediaUrl(channelSourceUrl, channelStorageKey);
        }
        return mediaUrl(
                platform == null ? "" : platform.getLogoSourceUrl(),
                platform == null ? "" : platform.getLogoStorageKey()
        );
    }

    private String mediaUrl(String sourceUrl, String storageKey) {
        if (assetUrlService == null) {
            return firstNotBlank(sourceUrl, storageKey);
        }
        return assetUrlService.resolve(sourceUrl, storageKey);
    }

    private WorkspaceRequestContext requireContext(WorkspaceRequestContext context) {
        if (context == null
                || context.getWorkspaceId() == null
                || context.getOperatorUserId() == null
                || !workspaceService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return context;
    }

    private String normalizeOptionalScene(String value) {
        String scene = clean(value);
        if (scene.isBlank()) {
            return "";
        }
        if (!List.of(SCENE_HOTLIST, SCENE_SUBSCRIPTION).contains(scene)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return scene;
    }

    private String normalizeOptionalType(String value) {
        String type = clean(value).toLowerCase();
        if (type.isBlank()) {
            return "";
        }
        if (!SCENE_HOTLIST.equals(type) && !SUBSCRIPTION_TYPES.contains(type)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return type;
    }

    private String requireSubscriptionType(String value) {
        String type = clean(value).toLowerCase();
        if (!SUBSCRIPTION_TYPES.contains(type)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return type;
    }

    private String activationPlanId(String scene, String value) {
        String planId = clean(value);
        if (planId.isBlank()) {
            return ACTIVATION_PLAN_NONE;
        }
        if (!SCENE_SUBSCRIPTION.equals(scene) || !ACTIVATION_PLAN_ID_PATTERN.matcher(planId).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return planId;
    }

    private boolean cursorAfter(
            LocalDateTime nextTime,
            Long nextId,
            LocalDateTime currentTime,
            Long currentId
    ) {
        if (nextTime == null || nextId == null) {
            return false;
        }
        if (currentTime == null || currentId == null) {
            return true;
        }
        int timeCompare = nextTime.compareTo(currentTime);
        return timeCompare > 0 || (timeCompare == 0 && nextId > currentId);
    }

    private String followLockKey(String followScene, String targetType, Long targetId) {
        return "inspiration-follow:"
                + clean(followScene)
                + ":"
                + clean(targetType)
                + ":"
                + targetId;
    }

    private <T extends com.pip.studio.common.entity.BaseEntity> Map<Long, T> rowsById(List<T> rows) {
        if (rows == null || rows.isEmpty()) {
            return new HashMap<>();
        }
        return rows.stream()
                .filter(row -> row != null && row.getId() != null)
                .collect(Collectors.toMap(
                        com.pip.studio.common.entity.BaseEntity::getId,
                        Function.identity(),
                        (left, right) -> left,
                        HashMap::new
                ));
    }

    private long value(Long value) {
        return value == null ? 0L : value;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = clean(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private record Target(
            String followScene,
            TbInspirationPlatform platform,
            TbInspirationChannel channel
    ) {
    }
}
