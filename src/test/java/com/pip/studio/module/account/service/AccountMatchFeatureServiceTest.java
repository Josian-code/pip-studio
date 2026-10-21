package com.pip.studio.module.account.service;

import com.pip.studio.module.account.model.dto.AccountMatchSignalsDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountSummaryDTO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AccountMatchFeatureServiceTest {
    private final AccountMatchFeatureService service = new AccountMatchFeatureService();

    @Test
    void completeChineseTopicInFinishedBodyIsNotLostToTheSixTermBudget() {
        var signals = new AccountMatchSignalsDTO("周末记录", "动手做点不一样的东西",
                "准备好工具和食材后，我们开始家庭烘焙，做一个蛋糕。", "", "", List.of("家庭烘焙"));
        var account = account(List.of("家庭烘焙"), "美食", "");
        assertThat(service.contentTerms(signals)).doesNotContain("家庭烘焙");
        assertThat(service.contentReasons(account, signals, service.contentTerms(signals)))
                .contains("成品主题与账号方向有字面关联")
                .doesNotContain("定稿与原目标方向未见字面重合，请人工核对");
    }

    @Test
    void domainAndPositioningAlsoExplainRelevanceWithoutTopicTags() {
        var signals = new AccountMatchSignalsDTO("AI", "", "", "", "", List.of());
        assertThat(service.contentReasons(account(List.of(), "AI", ""), signals, List.of()))
                .contains("成品主题与账号方向有字面关联");
        assertThat(service.contentReasons(account(List.of(), "", "AI for beginners"), signals,
                service.contentTerms(signals))).contains("成品主题与账号方向有字面关联");
    }

    @Test
    void originalTargetsDoNotPretendToBeEvidenceFromTheFinishedWork() {
        var signals = new AccountMatchSignalsDTO("旅游", "海边漫步", "海滩游记", "", "", List.of("家庭烘焙"));
        assertThat(service.contentReasons(account(List.of("家庭烘焙"), "美食", ""), signals,
                service.contentTerms(signals))).doesNotContain("成品主题与账号方向有字面关联");
        assertThat(service.contentText(signals)).doesNotContain("家庭烘焙");
    }

    @Test
    void textIsBoundedAndEmptySignalsRemainEmpty() {
        assertThat(service.contentText(new AccountMatchSignalsDTO("a".repeat(10000), "b".repeat(10000),
                "c".repeat(10000), "audience", "style", List.of("not evidence")))).hasSize(5514);
        assertThat(service.contentText(new AccountMatchSignalsDTO(null, null, null, null, null, null))).isBlank();
    }

    private PlatformAccountSummaryDTO account(List<String> topics, String domain, String positioning) {
        return new PlatformAccountSummaryDTO(1L, 100L, "fixture", "fixture", true, "account", "", "unconfigured",
                false, topics, topics.size(), "", "", 1, 3, "", 1, "userConfirmed", positioning,
                null, null, null, null, null, null, null, null, null, null, domain);
    }
}
