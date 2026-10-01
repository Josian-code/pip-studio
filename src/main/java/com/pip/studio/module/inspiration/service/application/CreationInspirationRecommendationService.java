package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.enums.PublishCapabilityStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.service.AccountProfileService;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.inspiration.model.dto.CreationHotspotSuggestionDTO;
import com.pip.studio.module.inspiration.model.dto.CreationInspirationSuggestionDTO;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import com.pip.studio.module.inspiration.model.form.InspirationSubscriptionListForm;
import com.pip.studio.module.inspiration.service.hotspot.HotspotLiveQueryService;
import com.pip.studio.module.publish.service.PlatformCapabilityQueryService;
import com.pip.studio.module.publish.model.dto.PublishCapabilityDetailDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** 账号画像到本人已订阅灵感的有界只读推荐；实际采用仍走 Brief 来源链。 */
@Service
@RequiredArgsConstructor
public class CreationInspirationRecommendationService {
    /** 每个画像方向最多读取二十条订阅结果，数据库负责物理限制。 */
    private static final int QUERY_LIMIT = 20;
    /** 单次最多展示十二条推荐，剩余来源仍可手动搜索。 */
    private static final int RESULT_LIMIT = 12;
    /** 只读取最多三个账号长期方向，不对完整私有画像进行无界搜索。 */
    private static final int DIRECTION_LIMIT = 3;
    /** 单页最多读取五十个真实场景。 */
    private static final int SCENE_LIMIT = 50;
    /** 推荐资格最多检查四页；超过预算保留未判定，不误报无可用场景。 */
    private static final int MAX_SCENE_PAGES = 4;
    /** 订阅关键词最大长度，与既有搜索长度兼容。 */
    private static final int MAX_DIRECTION_LENGTH = 64;

    private final AccountProfileService profileService;
    private final PlatformCapabilityQueryService capabilityService;
    private final SubscriptionQueryFacade subscriptionQueryFacade;
    private final HotspotLiveQueryService hotspotQueryService;

    /**
     * 按明确账号的长期领域与栏目推荐本人已订阅灵感；不改变画像、创建 Brief 或调用模型。
     *
     * @param context 当前 Workspace 与真实操作者
     * @param accountId 明确账号
     * @return 最多十二个有理由的来源建议；无画像时仅提示最近订阅，均允许跳过
     */
    public List<CreationInspirationSuggestionDTO> recommend(WorkspaceRequestContext context, Long accountId) {
        if (accountId == null || accountId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var profile = profileService.snapshot(context, accountId).profile();
        if (creationSceneAvailability(context, accountId) == SceneAvailability.NONE) {
            return List.of();
        }
        var directions = directions(profile);
        var result = new LinkedHashMap<Long, CreationInspirationSuggestionDTO>();
        for (String direction : directions.isEmpty() ? List.of("") : directions) {
            var form = new InspirationSubscriptionListForm();
            form.setLimit(QUERY_LIMIT);
            form.setKeyword(direction.length() > MAX_DIRECTION_LENGTH
                    ? direction.substring(0, MAX_DIRECTION_LENGTH) : direction);
            var page = subscriptionQueryFacade.listSubscriptions(context, form);
            for (var item : page.getItems()) {
                if (item.getItemId() != null) {
                    result.putIfAbsent(item.getItemId(), new CreationInspirationSuggestionDTO(item.getItemId(),
                            item.getChannelName(), item.getInspirationType(), item.getTitle(),
                            direction.isEmpty() ? "账号画像尚不完整，请自行核对受众与定位"
                                    : "与你的账号方向「" + direction + "」相关"));
                }
                if (result.size() >= RESULT_LIMIT) {
                    return List.copyOf(result.values());
                }
            }
        }
        return List.copyOf(result.values());
    }

    /**
     * 已选账号到公开热点的有界只读推荐；按长期方向搜索现有热榜，不因来源形式锁定成品形式。
     *
     * @param context 当前 Workspace 与真实操作者
     * @param accountId 当前已记录账号
     * @return 最多十二个可直采或进一步发散的热点；无画像时提示用户自行判断
     */
    public List<CreationHotspotSuggestionDTO> recommendHotspots(WorkspaceRequestContext context, Long accountId) {
        if (accountId == null || accountId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var profile = profileService.snapshot(context, accountId).profile();
        if (creationSceneAvailability(context, accountId) == SceneAvailability.NONE) {
            return List.of();
        }
        var result = new LinkedHashMap<Long, CreationHotspotSuggestionDTO>();
        for (String direction : directions(profile)) {
            var query = new HotspotListForm();
            query.setLimit(QUERY_LIMIT);
            query.setKeyword(direction.length() > MAX_DIRECTION_LENGTH
                    ? direction.substring(0, MAX_DIRECTION_LENGTH) : direction);
            var page = hotspotQueryService.listHotspots(query);
            if (page.getItems() == null) {
                continue;
            }
            for (var item : page.getItems()) {
                if (item.getId() == null || item.getChannelItemId() == null) {
                    continue;
                }
                String title = item.getDisplayTitle() == null || item.getDisplayTitle().isBlank()
                        ? item.getTitle() : item.getDisplayTitle();
                String source = item.getPlatformName() == null || item.getPlatformName().isBlank()
                        ? item.getChannelName() : item.getPlatformName();
                result.putIfAbsent(item.getId(), new CreationHotspotSuggestionDTO(item.getId(), title, source,
                        direction.isEmpty() ? "账号画像尚不完整，请自行核对热点与受众"
                                : "与你的账号方向「" + direction + "」相关"));
                if (result.size() >= RESULT_LIMIT) {
                    return List.copyOf(result.values());
                }
            }
        }
        return List.copyOf(result.values());
    }

    private SceneAvailability creationSceneAvailability(WorkspaceRequestContext context, Long accountId) {
        Set<Long> sceneIds = new HashSet<>();
        long expectedTotal = -1;
        PublishCapabilityDetailDTO firstPage = null;
        for (int page = 1; page <= MAX_SCENE_PAGES; page++) {
            var capabilities = capabilityService.detail(context, accountId, null, null, null, page, SCENE_LIMIT);
            if (capabilities.directoryBlockers().contains(PublishCapabilityReasonEnum.PLATFORM_DISABLED)
                    || capabilities.directoryBlockers().contains(PublishCapabilityReasonEnum.PLATFORM_UNREGISTERED)) {
                return SceneAvailability.NONE;
            }
            if (firstPage != null && (!Objects.equals(firstPage.platformKey(), capabilities.platformKey())
                    || !Objects.equals(firstPage.platformVersion(), capabilities.platformVersion())
                    || !Objects.equals(firstPage.accountVersion(), capabilities.accountVersion())
                    || firstPage.identityVersion() != capabilities.identityVersion()
                    || firstPage.authVersion() != capabilities.authVersion()
                    || !Objects.equals(firstPage.credentialVersion(), capabilities.credentialVersion())
                    || expectedTotal != capabilities.totalCount())) {
                return SceneAvailability.UNKNOWN;
            }
            if (firstPage == null) {
                firstPage = capabilities;
                expectedTotal = capabilities.totalCount();
            }
            if (expectedTotal < 0 || sceneIds.size() + capabilities.records().size() > expectedTotal) {
                return SceneAvailability.UNKNOWN;
            }
            if (expectedTotal == 0) {
                return SceneAvailability.NONE;
            }
            if (capabilities.records().isEmpty()
                    || sceneIds.size() + capabilities.records().size() < expectedTotal
                    && capabilities.records().size() < SCENE_LIMIT) {
                return SceneAvailability.UNKNOWN;
            }
            for (var record : capabilities.records()) {
                if (record.scene() == null || record.scene().id() == null
                        || !sceneIds.add(record.scene().id())) {
                    return SceneAvailability.UNKNOWN;
                }
            }
            if (capabilities.records().stream().anyMatch(scene ->
                    ("article".equals(scene.scene().contentType()) || "image".equals(scene.scene().contentType()))
                            && scene.create().status() != PublishCapabilityStatusEnum.BLOCKED
                            && scene.prepare().status() != PublishCapabilityStatusEnum.BLOCKED)) {
                return SceneAvailability.AVAILABLE;
            }
            if (sceneIds.size() >= expectedTotal) {
                return SceneAvailability.NONE;
            }
        }
        return SceneAvailability.UNKNOWN;
    }

    private enum SceneAvailability { AVAILABLE, NONE, UNKNOWN }

    private List<String> directions(AccountProfileSpecDTO profile) {
        var result = new ArrayList<String>();
        if (profile.domain() != null && !profile.domain().isBlank()) {
            result.add(profile.domain().strip());
        }
        for (String topic : profile.topics()) {
            if (topic != null && !topic.isBlank() && result.stream().noneMatch(topic.strip()::equals)
                    && result.size() < DIRECTION_LIMIT) {
                result.add(topic.strip());
            }
        }
        return result.isEmpty() ? List.of("") : List.copyOf(result);
    }
}
