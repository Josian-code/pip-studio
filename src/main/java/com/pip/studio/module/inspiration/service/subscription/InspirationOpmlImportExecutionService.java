package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewEntry;
import com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewSnapshot;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * OPML Job 的逐项导入执行器。网络校验交给首次激活采集，不占用导入 Job。
 */
@Service
@RequiredArgsConstructor
public class InspirationOpmlImportExecutionService {

    private final InspirationOpmlPreviewCacheService cacheService;
    private final InspirationCustomSubscriptionPersistenceService persistenceService;

    /**
     * 执行 OPML 导入并返回逐项摘要。
     */
    public ImportResult execute(
            WorkspaceRequestContext context,
            String previewToken,
            List<String> selectedKeys,
            String inspirationType,
            Consumer<ImportProgress> progressConsumer
    ) {
        InspirationOpmlPreviewSnapshot snapshot = cacheService.require(
                context.getWorkspaceId(),
                context.getOperatorUserId(),
                previewToken
        );
        Set<String> selected = selectedKeys == null
                ? Set.of()
                : new LinkedHashSet<>(selectedKeys);
        List<InspirationOpmlPreviewEntry> targets = snapshot.items().stream()
                .filter(item -> !"duplicate".equals(item.status()))
                .filter(item -> selected.isEmpty() || selected.contains(item.itemKey()))
                .toList();
        String activationPlanId = "opml_" + previewToken.substring(0, Math.min(24, previewToken.length()));
        int succeeded = 0;
        List<ImportFailure> failures = new ArrayList<>();
        for (int index = 0; index < targets.size(); index++) {
            InspirationOpmlPreviewEntry item = targets.get(index);
            try {
                persistenceService.createOrReuseImportedFeed(
                        context,
                        item.feedUrl(),
                        item.title(),
                        inspirationType,
                        item.homeUrl(),
                        activationPlanId
                );
                succeeded++;
            } catch (Exception ex) {
                failures.add(new ImportFailure(
                        item.itemKey(),
                        item.title(),
                        item.feedUrl(),
                        clean(ex.getMessage())
                ));
            }
            int processed = index + 1;
            if (progressConsumer != null
                    && (processed == targets.size() || processed % 100 == 0)) {
                progressConsumer.accept(new ImportProgress(
                        processed,
                        targets.size(),
                        succeeded,
                        failures.size()
                ));
            }
        }
        return new ImportResult(
                targets.size(),
                succeeded,
                failures.size(),
                activationPlanId,
                List.copyOf(failures)
        );
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    public record ImportProgress(int processed, int total, int succeeded, int failed) {
    }

    public record ImportFailure(String itemKey, String title, String feedUrl, String reason) {
    }

    public record ImportResult(
            int total,
            int succeeded,
            int failed,
            String activationPlanId,
            List<ImportFailure> failures
    ) {
    }
}
