package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.entity.TbInspirationIndustry;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class HotspotIndustryDictionaryTest {
    private final HotspotTextClassifier classifier = new HotspotTextClassifier();

    @Test
    void databaseRulesControlNamesExclusionsAmbiguityPriorityAndEnglishBoundaries() {
        var ai = industry("ai", "人工智能", "[\"ai\",\"模型\",\"openai\"]", 100);
        ai.setNegativeKeywordJson("[\"模型玩具\"]");
        ai.setAmbiguousTermsJson("[\"模型\"]");
        var other = industry("other", "其他", "[]", 0);
        var rules = classifier.compile(List.of(ai, other));
        assertThat(rules.classify("daily newsletter", "", "").getFirst().industryKey()).isEqualTo("other");
        assertThat(rules.classify("模型发布", "", "").getFirst().industryKey()).isEqualTo("other");
        assertThat(rules.classify("OpenAI 模型发布", "", "").getFirst().industryName()).isEqualTo("人工智能");
        assertThat(rules.classify("AI 模型玩具", "", "").getFirst().industryKey()).isEqualTo("other");
        assertThat(rules.classify("OpenAI", "", "").getFirst().matchedKeywords()).containsExactly("openai");
        var custom = industry("custom", "运营新增行业", "[\"openai\"]", 1000);
        assertThat(classifier.compile(List.of(ai, custom, other)).classify("OpenAI", "", "").getFirst().industryKey()).isEqualTo("custom");
        ai.setKeywordJson("[]");
        assertThat(classifier.compile(List.of(ai, other)).classify("AI", "", "").getFirst().industryKey()).isEqualTo("other");
        assertThat(rules.classify("AI", "", "").getFirst().industryKey()).isEqualTo("ai");
    }

    @Test
    void inactiveAndSourceRulesDoNotClassifyWhileHiddenActiveRulesStillDo() {
        var content = industry("custom", "自定义", "[\"专属词\"]", 100);
        content.setVisible(false);
        var other = industry("other", "其他", "[]", 0);
        assertThat(classifier.compile(List.of(content, other)).classify("专属词", "", "").getFirst().industryKey()).isEqualTo("custom");
        content.setLifecycleStatus("disabled");
        assertThat(classifier.compile(List.of(content, other)).classify("专属词", "", "").getFirst().industryKey()).isEqualTo("other");
        content.setLifecycleStatus("active");
        content.setClassificationScope("source");
        assertThat(classifier.compile(List.of(content, other)).classify("专属词", "", "").getFirst().industryKey()).isEqualTo("other");
    }

    @Test
    void reusesIdenticalDictionariesAndInputsButInvalidatesOnActualRuleChanges() {
        var ai = industry("ai", "人工智能", "[\"openai\"]", 100);
        var other = industry("other", "其他", "[]", 0);
        var rules = classifier.compile(List.of(ai, other));
        assertThat(classifier.compile(List.of(other, ai))).isSameAs(rules);
        var result = rules.classify("OpenAI", "", "");
        assertThat(rules.classify("OpenAI", "", "")).isSameAs(result);
        assertThat(rules.classify("unrelated", "", "").getFirst().industryKey()).isEqualTo("other");
        assertThat(rules.classify("unrelated", "OpenAI", "").getFirst().industryKey()).isEqualTo("ai");
        ai.setNegativeKeywordJson("[\"openai\"]");
        var updated = classifier.compile(List.of(ai, other));
        assertThat(updated).isNotSameAs(rules);
        assertThat(updated.classify("OpenAI", "", "").getFirst().industryKey()).isEqualTo("other");
        assertThat(rules.classify("OpenAI", "", "")).isSameAs(result);
    }

    private TbInspirationIndustry industry(String key, String name, String words, int priority) {
        var row = new TbInspirationIndustry();
        row.setIndustryKey(key);
        row.setIndustryName(name);
        row.setClassificationScope("content");
        row.setLifecycleStatus("active");
        row.setKeywordJson(words);
        row.setMatchWeight(priority);
        return row;
    }
}
