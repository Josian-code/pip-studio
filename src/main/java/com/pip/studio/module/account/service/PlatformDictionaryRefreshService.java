package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformDictionaryRefreshRun;
import com.pip.studio.module.account.entity.TbPlatformDictionarySnapshot;
import com.pip.studio.module.account.mapper.TbPlatformDictionaryRefreshRunMapper;
import com.pip.studio.module.account.mapper.TbPlatformDictionarySnapshotMapper;
import com.pip.studio.module.account.model.dto.PlatformDictionaryRefreshRunDTO;
import com.pip.studio.module.account.model.form.PlatformDictionaryRefreshForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.external.publish.client.PlatformDictionaryProvider;
import com.pip.studio.module.external.publish.client.PlatformDictionaryProviderRegistry;
import com.pip.studio.module.external.publish.model.dto.PlatformDictionaryFetchRequestDTO;
import com.pip.studio.module.external.publish.model.dto.PlatformDictionaryFetchResultDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.config.redis.DistributedLockService;
import com.pip.studio.config.redis.RedisConstant;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RESOURCE_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/**
 * 平台动态字典刷新 Owner。
 *
 * <p>刷新必须经过已部署 Provider，刷新结果追加为不可变快照；没有 Provider、
 * Provider 失败或返回结构不合法时只记录明确状态，不把旧值或空值标成成功。</p>
 */
@Service
@RequiredArgsConstructor
public class PlatformDictionaryRefreshService {
    private static final int MAX_PAGE_SIZE = 100;
    private static final int SCHEDULE_BATCH_SIZE = 50;
    private static final int RETRY_WINDOW_MINUTES = 10;
    private static final int REFRESH_AHEAD_MINUTES = 15;
    private static final String RUNNING = "running";
    private static final String SUCCEEDED = "succeeded";
    private static final String FAILED = "failed";
    private static final String UNAVAILABLE = "unavailable";
    private static final int LOCK_WAIT_MILLIS = 0;
    private static final int LOCK_LEASE_MILLIS = 120_000;
    private static final int STALE_RUN_MINUTES = 10;

    private final TbPlatformDictionarySnapshotMapper snapshots;
    private final TbPlatformDictionaryRefreshRunMapper runs;
    private final SocialPlatformCatalogService catalog;
    private final PlatformDictionaryProviderRegistry providers;
    private final AdminPermissionService permissions;
    private final AuditLogService audit;
    private final Validator validator;
    private final PlatformTransactionManager transactionManager;
    private final DistributedLockService distributedLocks;

    /** 手工刷新一个已有字典快照，返回可恢复的原请求事实。 */
    public PlatformDictionaryRefreshRunDTO refresh(CurrentUserIdentity actor, PlatformDictionaryRefreshForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RESOURCE_EDIT);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        validateTarget(form.platformKey(), form.sceneKey());
        return refreshInternal(form.platformKey(), clean(form.sceneKey()), form.dictionaryKey().strip(),
                form.requestId().strip(), actor.userId());
    }

    /** 按原请求键读取刷新事实，不重复调用 Provider。 */
    public PlatformDictionaryRefreshRunDTO byRequest(CurrentUserIdentity actor, String requestId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (requestId == null || requestId.isBlank() || requestId.length() > 128) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var row = runs.findByRequestId(requestId.strip());
        if (row == null) throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        return toDto(row);
    }

    /** 分页读取指定平台的刷新记录。 */
    public PageResponseVO<PlatformDictionaryRefreshRunDTO> page(CurrentUserIdentity actor, String platformKey,
            String sceneKey, String dictionaryKey, int page, int size) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (platformKey == null || platformKey.isBlank() || page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        catalog.platform(platformKey);
        var result = runs.selectPage(new Page<>(page, size), Wrappers.<TbPlatformDictionaryRefreshRun>lambdaQuery()
                .eq(TbPlatformDictionaryRefreshRun::getPlatformKey, platformKey)
                .eq(sceneKey != null && !sceneKey.isBlank(), TbPlatformDictionaryRefreshRun::getSceneKey, sceneKey)
                .eq(dictionaryKey != null && !dictionaryKey.isBlank(),
                        TbPlatformDictionaryRefreshRun::getDictionaryKey, dictionaryKey)
                .orderByDesc(TbPlatformDictionaryRefreshRun::getStartedAt)
                .orderByDesc(TbPlatformDictionaryRefreshRun::getId));
        return new PageResponseVO<>(result.getRecords().stream().map(this::toDto).toList(), result.getTotal());
    }

    /**
     * 定时扫描即将过期的最新快照。没有 Provider 时会留下 unavailable 事实，
     * 并由 SQL 的近期尝试窗口限流，不会持续无界重试。
     */
    @Scheduled(
            initialDelayString = "${pip-studio.platform.dictionary-refresh-initial-delay-ms:30000}",
            fixedDelayString = "${pip-studio.platform.dictionary-refresh-ms:300000}")
    public void refreshExpiring() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        snapshots.selectRefreshCandidates(now.plusMinutes(REFRESH_AHEAD_MINUTES),
                        now.minusMinutes(RETRY_WINDOW_MINUTES), SCHEDULE_BATCH_SIZE)
                .forEach(snapshot -> {
                    String requestId = "scheduled:" + UUID.randomUUID();
                    try {
                        refreshInternal(snapshot.getPlatformKey(), snapshot.getSceneKey(), snapshot.getDictionaryKey(),
                                requestId, 0L);
                    } catch (RuntimeException ignored) {
                        // 失败事实已在 refreshInternal 中记录，调度线程不能因单个字典终止。
                    }
                });
    }

    private PlatformDictionaryRefreshRunDTO refreshInternal(String platformKey, String sceneKey,
            String dictionaryKey, String requestId, Long operatorId) {
        String lockKey = RedisConstant.PLATFORM_DICTIONARY_REFRESH_LOCK + platformKey + ":"
                + nullToEmpty(sceneKey) + ":" + dictionaryKey;
        try {
            DistributedLockService.Lease lease = distributedLocks.tryAcquire(lockKey, LOCK_WAIT_MILLIS,
                    LOCK_LEASE_MILLIS);
            if (lease == null) {
                TbPlatformDictionaryRefreshRun running = running(platformKey, sceneKey, dictionaryKey);
                if (running != null) return toDto(running);
                throw new BusinessException(Code.PLATFORM_DICTIONARY_REFRESH_BUSY);
            }
            try (lease) {
                return refreshLocked(platformKey, sceneKey, dictionaryKey, requestId, operatorId);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new BusinessException(Code.PLATFORM_DICTIONARY_REFRESH_FAILED, "字典刷新锁等待被中断");
        }
    }

    private PlatformDictionaryRefreshRunDTO refreshLocked(String platformKey, String sceneKey,
            String dictionaryKey, String requestId, Long operatorId) {
        TbPlatformDictionarySnapshot previous = latest(platformKey, sceneKey, dictionaryKey);
        if (previous == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND, "没有可刷新的字典快照");
        }
        recoverStaleRuns(platformKey, sceneKey, dictionaryKey);
        String requestHash = DigestUtil.sha256Hex(platformKey + "\n" + nullToEmpty(sceneKey) + "\n"
                + dictionaryKey + "\n" + previous.getSource());
        TbPlatformDictionaryRefreshRun existing = runs.findByRequestId(requestId);
        if (existing != null) {
            if (!requestHash.equals(existing.getRequestHash())) {
                throw new BusinessException(Code.PLATFORM_CONFIG_REQUEST_CONFLICT);
            }
            return toDto(existing);
        }

        TbPlatformDictionaryRefreshRun run = new TbPlatformDictionaryRefreshRun();
        run.setId(IdWorker.getId());
        run.setRequestId(requestId);
        run.setRequestHash(requestHash);
        run.setPlatformKey(platformKey);
        run.setSceneKey(sceneKey);
        run.setDictionaryKey(dictionaryKey);
        run.setSource(previous.getSource());
        run.setPreviousSnapshotId(previous.getId());
        run.setStatus(RUNNING);
        run.setStartedAt(LocalDateTime.now(ZoneOffset.UTC));
        run.setCreateUserId(operatorId == null ? 0L : operatorId);
        run.setUpdateUserId(operatorId == null ? 0L : operatorId);
        run.setVersion(0L);
        try {
            runs.insert(run);
        } catch (DuplicateKeyException duplicate) {
            var replay = runs.findByRequestId(requestId);
            if (replay != null && requestHash.equals(replay.getRequestHash())) return toDto(replay);
            throw new BusinessException(Code.PLATFORM_CONFIG_REQUEST_CONFLICT);
        }

        PlatformDictionaryProvider provider = providers.find(previous.getSource());
        if (provider == null) {
            return finishTerminal(run, UNAVAILABLE, Code.PLATFORM_DICTIONARY_PROVIDER_UNAVAILABLE,
                    "当前 source 没有已部署的字典 Provider", null);
        }
        try {
            PlatformDictionaryFetchResultDTO result = provider.fetch(new PlatformDictionaryFetchRequestDTO(
                    platformKey, sceneKey, dictionaryKey, previous.getExternalVersion()));
            validateResult(result);
            return completeSuccess(run, previous, result, operatorId);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return finishTerminal(run, FAILED, Code.PLATFORM_DICTIONARY_REFRESH_FAILED,
                    "字典 Provider 调用被中断", null);
        } catch (BusinessException failure) {
            return finishTerminal(run, FAILED, Code.PLATFORM_DICTIONARY_REFRESH_FAILED,
                    "字典 Provider 返回结果不可用", null);
        } catch (RuntimeException failure) {
            return finishTerminal(run, FAILED, Code.PLATFORM_DICTIONARY_REFRESH_FAILED,
                    "字典 Provider 调用失败", null);
        }
    }

    private TbPlatformDictionaryRefreshRun running(String platformKey, String sceneKey, String dictionaryKey) {
        return runs.selectOne(Wrappers.<TbPlatformDictionaryRefreshRun>lambdaQuery()
                .eq(TbPlatformDictionaryRefreshRun::getPlatformKey, platformKey)
                .eq(sceneKey != null, TbPlatformDictionaryRefreshRun::getSceneKey, sceneKey)
                .isNull(sceneKey == null, TbPlatformDictionaryRefreshRun::getSceneKey)
                .eq(TbPlatformDictionaryRefreshRun::getDictionaryKey, dictionaryKey)
                .eq(TbPlatformDictionaryRefreshRun::getStatus, RUNNING)
                .orderByDesc(TbPlatformDictionaryRefreshRun::getStartedAt)
                .last("LIMIT 1"));
    }

    private void recoverStaleRuns(String platformKey, String sceneKey, String dictionaryKey) {
        LocalDateTime cutoff = LocalDateTime.now(ZoneOffset.UTC).minusMinutes(STALE_RUN_MINUTES);
        var stale = runs.selectList(Wrappers.<TbPlatformDictionaryRefreshRun>lambdaQuery()
                .eq(TbPlatformDictionaryRefreshRun::getPlatformKey, platformKey)
                .eq(sceneKey != null, TbPlatformDictionaryRefreshRun::getSceneKey, sceneKey)
                .isNull(sceneKey == null, TbPlatformDictionaryRefreshRun::getSceneKey)
                .eq(TbPlatformDictionaryRefreshRun::getDictionaryKey, dictionaryKey)
                .eq(TbPlatformDictionaryRefreshRun::getStatus, RUNNING)
                .lt(TbPlatformDictionaryRefreshRun::getStartedAt, cutoff));
        for (TbPlatformDictionaryRefreshRun row : stale) {
            row.setStatus(FAILED);
            row.setErrorCode(String.valueOf(Code.PLATFORM_DICTIONARY_REFRESH_FAILED.getCode()));
            row.setErrorMessage("刷新进程已超时或实例中断，系统已恢复为失败状态");
            row.setFinishedAt(LocalDateTime.now(ZoneOffset.UTC));
            if (runs.updateById(row) == 1) {
                audit.recordSystemAction(row.getUpdateUserId(), "platform_dictionary_refresh_run", row.getId(),
                        "socialPlatform.dictionary.refresh.recover", RUNNING, FAILED, "succeeded",
                        String.valueOf(Code.PLATFORM_DICTIONARY_REFRESH_FAILED.getCode()),
                        JsonPayloads.objectNode().put("platformKey", platformKey)
                                .put("dictionaryKey", dictionaryKey).put("reason", "stale_running"));
            }
        }
    }

    private PlatformDictionaryRefreshRunDTO completeSuccess(TbPlatformDictionaryRefreshRun run,
            TbPlatformDictionarySnapshot previous, PlatformDictionaryFetchResultDTO result, Long operatorId) {
        return inTransaction(() -> {
            TbPlatformDictionarySnapshot next = new TbPlatformDictionarySnapshot();
            next.setId(IdWorker.getId());
            next.setPlatformKey(previous.getPlatformKey());
            next.setSceneKey(previous.getSceneKey());
            next.setDictionaryKey(previous.getDictionaryKey());
            next.setExternalVersion(result.externalVersion().strip());
            next.setSource(previous.getSource());
            next.setValuesJson(JsonPayloads.parseJson(result.valuesJson()).toString());
            next.setStatus("active");
            next.setFetchedAt(LocalDateTime.now(ZoneOffset.UTC));
            next.setExpiresAt(result.expiresAt());
            next.setCreateUserId(operatorId == null ? 0L : operatorId);
            next.setUpdateUserId(operatorId == null ? 0L : operatorId);
            next.setVersion(0L);
            if (snapshots.insert(next) != 1) throw new BusinessException(Code.DB_EXCEPTION);
            return finishInTransaction(run, SUCCEEDED, null, null, next);
        });
    }

    private PlatformDictionaryRefreshRunDTO finishTerminal(TbPlatformDictionaryRefreshRun run, String status,
            Code errorCode, String errorMessage, TbPlatformDictionarySnapshot next) {
        return inTransaction(() -> finishInTransaction(run, status, errorCode, errorMessage, next));
    }

    private PlatformDictionaryRefreshRunDTO finishInTransaction(TbPlatformDictionaryRefreshRun run, String status,
            Code errorCode, String errorMessage, TbPlatformDictionarySnapshot next) {
        run.setStatus(status);
        run.setErrorCode(errorCode == null ? null : String.valueOf(errorCode.getCode()));
        run.setErrorMessage(errorMessage);
        run.setNewSnapshotId(next == null ? null : next.getId());
        run.setFinishedAt(LocalDateTime.now(ZoneOffset.UTC));
        if (runs.updateById(run) != 1) throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        audit.recordSystemAction(run.getUpdateUserId(), "platform_dictionary_refresh_run", run.getId(),
                "socialPlatform.dictionary.refresh", RUNNING, status, "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("platformKey", run.getPlatformKey())
                        .put("dictionaryKey", run.getDictionaryKey())
                        .put("status", status));
        return toDto(run);
    }

    private <T> T inTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return Objects.requireNonNull(transaction.execute(status -> action.get()));
    }

    private void validateTarget(String platformKey, String sceneKey) {
        catalog.platform(platformKey);
        if (sceneKey != null && !sceneKey.isBlank()
                && !platformKey.equals(catalog.scene(sceneKey).platformKey())) {
            throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
        }
    }

    private TbPlatformDictionarySnapshot latest(String platformKey, String sceneKey, String dictionaryKey) {
        return snapshots.selectOne(Wrappers.<TbPlatformDictionarySnapshot>lambdaQuery()
                .eq(TbPlatformDictionarySnapshot::getPlatformKey, platformKey)
                .eq(sceneKey != null, TbPlatformDictionarySnapshot::getSceneKey, sceneKey)
                .isNull(sceneKey == null, TbPlatformDictionarySnapshot::getSceneKey)
                .eq(TbPlatformDictionarySnapshot::getDictionaryKey, dictionaryKey)
                .orderByDesc(TbPlatformDictionarySnapshot::getId)
                .last("LIMIT 1"));
    }

    private void validateResult(PlatformDictionaryFetchResultDTO result) {
        if (result == null || result.externalVersion() == null || result.externalVersion().isBlank()
                || result.valuesJson() == null || result.valuesJson().isBlank()
                || result.expiresAt() == null
                || !result.expiresAt().isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new BusinessException(Code.PLATFORM_DICTIONARY_REFRESH_FAILED);
        }
        var values = JsonPayloads.parseJson(result.valuesJson());
        if (values == null || !(values.isArray() || values.isObject())) {
            throw new BusinessException(Code.PLATFORM_DICTIONARY_REFRESH_FAILED);
        }
    }

    private PlatformDictionaryRefreshRunDTO toDto(TbPlatformDictionaryRefreshRun row) {
        return new PlatformDictionaryRefreshRunDTO(row.getId(), row.getRequestId(), row.getPlatformKey(),
                row.getSceneKey(), row.getDictionaryKey(), row.getSource(), row.getPreviousSnapshotId(),
                row.getNewSnapshotId(), row.getStatus(), row.getErrorCode(), row.getErrorMessage(),
                row.getStartedAt(), row.getFinishedAt(), row.getVersion());
    }

    private String clean(String value) {
        if (value == null) return null;
        String result = value.strip();
        return result.isEmpty() ? null : result;
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
