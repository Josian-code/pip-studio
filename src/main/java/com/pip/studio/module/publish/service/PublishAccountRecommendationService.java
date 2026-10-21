package com.pip.studio.module.publish.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.enums.PublishCapabilityStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.account.service.AccountMatchFeatureService;
import com.pip.studio.module.account.model.dto.AccountMatchSignalsDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountSummaryDTO;
import com.pip.studio.module.content.service.ContentRecommendationSignalsService;
import com.pip.studio.module.publish.model.vo.PublishAccountRecommendationVO;
import com.pip.studio.module.publish.model.vo.PublishAccountRecommendationResultVO;
import com.pip.studio.module.publish.model.dto.PublishCapabilityDetailDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Objects;
import java.time.Instant;

/** 只读推荐编排：账号画像归 account，冻结成品归 content，资格归 publish。 */
@Service
@RequiredArgsConstructor
public class PublishAccountRecommendationService {
    /** 账号 Owner 召回上限；多读一条只用于判断截断。 */
    private static final int CANDIDATE_LIMIT = 100;
    /** 单次最多召回一百个账号，随后仅对前二十四个进行实时能力复核。 */
    private static final int CAPABILITY_CHECK_LIMIT = 24;
    /** 推荐最多覆盖十个平台，每个平台只展示一个默认账号。 */
    private static final int RECOMMENDATION_LIMIT = 10;
    /** 每个场景物理分页最多五十条。 */
    private static final int SCENE_PAGE_SIZE = 50;
    /** 每账号最多四页，达到后不循环重扫。 */
    private static final int SCENE_PAGE_LIMIT = 4;

    private final WorkspaceService workspaceService;
    private final ContentRecommendationSignalsService contentSignalsService;
    private final PlatformAccountService accountService;
    private final AccountMatchFeatureService matchFeatures;
    private final PlatformCapabilityQueryService capabilityService;
    private final PublishRecommendationFeedbackService feedbackService;

    /**
     * 按已冻结内容推荐真实平台账号；仅查询现有事实，用户仍须自行选择和最终确认。
     *
     * @param context 明确 Workspace 与操作者
     * @param contentBodyId 精确冻结正文 ID
     * @return 有解释的有界账号建议；空列表时仍可手动搜索
     */
    public PublishAccountRecommendationResultVO recommend(WorkspaceRequestContext context, Long contentBodyId) {
        if (contentBodyId == null || contentBodyId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_READ);
        var scan = new ScanState();
        var signals = contentSignalsService.frozenSignals(context, contentBodyId);
        String contentType = signals.contentType();
        var matchSignals = new AccountMatchSignalsDTO(signals.title(), signals.summary(), signals.bodyExcerpt(),
                signals.audience(), signals.writingStyle(), signals.targetTopics());
        List<String> terms = matchFeatures.contentTerms(matchSignals);
        var recalled = accountService.recommendationCandidateBatch(context, contentType, terms,
                matchFeatures.preferenceTerms(signals.audience(), 4),
                matchFeatures.preferenceTerms(signals.writingStyle(), 2), matchFeatures.contentText(matchSignals));
        var candidateIds = new HashSet<Long>();
        var candidates = recalled.records().stream().filter(value -> {
            if (candidateIds.add(value.id())) return true;
            scan.changed = true;
            return false;
        }).toList();
        var marked = feedbackService.markedCandidates(context, contentBodyId,
                candidates.stream().map(account -> account.id()).toList());
        var eligible = candidates.stream().filter(value -> !marked.contains(value.id())).toList();
        var firstByPlatform = new LinkedHashMap<String, PlatformAccountSummaryDTO>();
        eligible.forEach(account -> firstByPlatform.putIfAbsent(account.platformKey(), account));
        var checks = new ArrayList<>(firstByPlatform.values());
        for (var account : eligible) {
            if (!Objects.equals(firstByPlatform.get(account.platformKey()).id(), account.id())) checks.add(account);
        }
        var selected = new LinkedHashMap<String, PublishAccountRecommendationVO>();
        var seenAccounts = new HashSet<Long>();
        for (var account : checks) {
            if (selected.size() >= RECOMMENDATION_LIMIT) {
                scan.platformTruncated = true;
                break;
            }
            if (!seenAccounts.add(account.id())) {
                scan.changed = true;
                continue;
            }
            if (!Objects.equals(account.workspaceId(), context.getWorkspaceId())) {
                scan.changed = true;
                continue;
            }
            var prior = selected.get(account.platformKey());
            if (prior != null && !prior.needsAttention()) continue;
            if (scan.checkedAccounts >= CAPABILITY_CHECK_LIMIT) {
                scan.capabilityTruncated = true;
                break;
            }
            scan.checkedAccounts++;
            var scene = scanAccount(context, contentBodyId, contentType, account, scan);
            if (scene == null) continue;
            var reasons = new java.util.ArrayList<>(matchFeatures.contentReasons(account, matchSignals, terms));
            reasons.add("当前形式通过基础场景检查，媒体规格仍需准备时核对");
            var recommendation = PublishAccountRecommendationVO.from(account, scene, reasons);
            if (prior == null || prior.needsAttention() && !recommendation.needsAttention()) {
                selected.put(account.platformKey(), recommendation);
            }
        }
        return new PublishAccountRecommendationResultVO(List.copyOf(selected.values()),
                new PublishAccountRecommendationResultVO.ScanVO(CANDIDATE_LIMIT, CAPABILITY_CHECK_LIMIT,
                        RECOMMENDATION_LIMIT, SCENE_PAGE_SIZE, SCENE_PAGE_LIMIT, scan.checkedAccounts,
                        scan.checkedScenes, recalled.truncated(), scan.capabilityTruncated, scan.platformTruncated,
                        scan.sceneTruncated, scan.changed, scan.startedAt));
    }

    private PublishCapabilityDetailDTO.SceneDTO scanAccount(WorkspaceRequestContext context, Long bodyId,
            String contentType, PlatformAccountSummaryDTO account, ScanState scan) {
        var seenScenes = new HashSet<String>();
        PublishCapabilityDetailDTO first = null;
        PublishCapabilityDetailDTO.SceneDTO best = null;
        String lastKey = null;
        for (int page = 1; page <= SCENE_PAGE_LIMIT; page++) {
            PublishCapabilityDetailDTO facts;
            try {
                facts = capabilityService.detail(context, account.id(), null, bodyId, null, contentType,
                        page, SCENE_PAGE_SIZE);
            } catch (BusinessException exception) {
                if (Objects.equals(exception.getCodeInt(), Code.PLATFORM_ACCOUNT_NOT_FOUND.getCode())) {
                    scan.changed = true;
                    return best;
                }
                throw exception;
            }
            if (!Objects.equals(facts.workspaceId(), context.getWorkspaceId())
                    || !Objects.equals(facts.accountId(), account.id())
                    || !Objects.equals(facts.platformKey(), account.platformKey())
                    || first != null && !sameFacts(first, facts)) {
                scan.changed = true;
                return best;
            }
            if (first == null) first = facts;
            for (var candidate : facts.records()) {
                String key = candidate.scene().sceneKey();
                if (key == null || !Objects.equals(candidate.scene().platformKey(), account.platformKey())
                        || !Objects.equals(candidate.scene().contentType(), contentType)
                        || !seenScenes.add(key) || lastKey != null && key.compareTo(lastKey) <= 0) {
                    scan.changed = true;
                    return best;
                }
                lastKey = key;
                scan.checkedScenes++;
                if (candidate.prepare().status() != PublishCapabilityStatusEnum.BLOCKED
                        && candidate.adapter() != null && candidate.adapter().preparationIntegrated()
                        && (best == null || best.submit().status() == PublishCapabilityStatusEnum.BLOCKED
                            && candidate.submit().status() != PublishCapabilityStatusEnum.BLOCKED)) best = candidate;
            }
            if ((long) page * SCENE_PAGE_SIZE >= facts.totalCount()) return best;
            if (facts.records().size() != SCENE_PAGE_SIZE) {
                scan.changed = true;
                return best;
            }
            if (page == SCENE_PAGE_LIMIT) scan.sceneTruncated = true;
        }
        return best;
    }

    private boolean sameFacts(PublishCapabilityDetailDTO first, PublishCapabilityDetailDTO next) {
        return Objects.equals(first.platformVersion(), next.platformVersion())
                && Objects.equals(first.accountVersion(), next.accountVersion())
                && first.identityVersion() == next.identityVersion() && first.authVersion() == next.authVersion()
                && Objects.equals(first.credentialVersion(), next.credentialVersion())
                && Objects.equals(first.content(), next.content()) && first.totalCount() == next.totalCount();
    }

    /** 单次请求的计数，不进入缓存或业务表，不替代执行前权威复核。 */
    private static final class ScanState {
        private final Instant startedAt = Instant.now();
        private int checkedAccounts;
        private int checkedScenes;
        private boolean capabilityTruncated;
        private boolean platformTruncated;
        private boolean sceneTruncated;
        private boolean changed;
    }
}
