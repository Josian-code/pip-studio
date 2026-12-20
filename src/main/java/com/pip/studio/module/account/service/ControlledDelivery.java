package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.publish.service.adapter.LocalHandoff;
import com.pip.studio.module.publish.service.adapter.TelegramArticleAdapter;
import com.pip.studio.module.publish.service.adapter.TelegramGalleryAdapter;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/** 受控联调按精确协议区分证据，未知动作或平台组合不能进入验证。 */
final class ControlledDelivery {
    static final String HANDOFF_RUN = "controlledHandoffReceipt";
    static final String SUBMIT_RUN = "controlledSubmissionReceipt";
    static final String DRAFT_RUN = "controlledDraftReceipt";

    private ControlledDelivery() {}

    static boolean telegram(String platform, String adapter) {
        return "telegram".equals(platform) && (TelegramGalleryAdapter.KEY.equals(adapter) || TelegramArticleAdapter.KEY.equals(adapter));
    }

    static boolean localHandoff(String platform, String adapter) {
        return LocalHandoff.supports(platform, adapter);
    }

    static boolean supportsSubmission(String platform, String adapter, Environment environment) {
        return telegram(platform, adapter) || "test_review".equals(platform)
                && "test_review_adapter".equals(adapter) && environment.acceptsProfiles(Profiles.of("test & !prod"));
    }

    static boolean supportsHandoff(String platform, String adapter, String strategy) {
        return LocalHandoff.supports(platform, adapter, strategy)
                || "test_handoff".equals(platform) && "test_handoff_adapter".equals(adapter)
                && "test_handoff_manual".equals(strategy);
    }

    static String runType(String action) {
        return switch (action) {
            case "saveDraft" -> DRAFT_RUN;
            case "submit" -> SUBMIT_RUN;
            case "handoff" -> HANDOFF_RUN;
            default -> throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        };
    }

    static String receiptType(String action) {
        return switch (action) {
            case "saveDraft" -> "draftSaved";
            case "submit" -> "accepted";
            case "handoff" -> "handedOff";
            default -> throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        };
    }
}
