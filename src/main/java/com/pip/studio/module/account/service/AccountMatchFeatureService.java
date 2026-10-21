package com.pip.studio.module.account.service;

import com.pip.studio.module.account.model.dto.PlatformAccountSummaryDTO;
import com.pip.studio.module.account.model.dto.AccountMatchSignalsDTO;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** 画像与来源/成品共用的可解释主题特征，不持久化另一份画像。 */
@Service
public class AccountMatchFeatureService {
    /** 每份内容最多抽取六个本地主题词，避免全正文查询。 */
    private static final int TERM_LIMIT = 6;
    /** 中英文短语的本地切分模式，非语义判断。 */
    private static final Pattern WORD = Pattern.compile("[\\p{IsHan}]{2,}|[\\p{L}\\p{N}]{2,}");

    /**
     * 从标题和摘要抽取短词；只读本地文本，不调用模型或其他服务。
     *
     * @param title 来源或成品标题
     * @param summary 来源或成品摘要
     * @return 最多六个有界主题词
     */
    public List<String> terms(String title, String summary) {
        var terms = new LinkedHashSet<String>();
        String source = ((title == null ? "" : title) + " " + (summary == null ? "" : summary))
                .toLowerCase(Locale.ROOT);
        var matcher = WORD.matcher(source);
        while (matcher.find() && terms.size() < TERM_LIMIT) {
            String word = matcher.group();
            if (word.length() > 32) {
                word = word.substring(0, 32);
            }
            terms.add(word);
            if (word.codePoints().allMatch(code -> Character.UnicodeScript.of(code) == Character.UnicodeScript.HAN)
                    && word.length() > 2) {
                for (int i = 0; i + 2 <= word.length() && terms.size() < TERM_LIMIT; i += 2) {
                    terms.add(word.substring(i, i + 2));
                }
            }
        }
        return List.copyOf(terms);
    }

    /**
     * 为冻结成品构造有限主题词；留出正文名额，防止标题和摘要占满召回预算。
     *
     * @param signals 当前成品的有界字面信号
     * @return 最多六项字面主题词，不是语义分类
     */
    public List<String> contentTerms(AccountMatchSignalsDTO signals) {
        var result = new LinkedHashSet<String>();
        terms(signals.title(), signals.summary()).stream().limit(4).forEach(result::add);
        terms(signals.bodyExcerpt(), "").stream().limit(2).forEach(result::add);
        return result.stream().limit(TERM_LIMIT).toList();
    }

    /** 用定稿的有界文字反查完整领域/主题，避免中文分词漏掉用户配置的关键词。 */
    public String contentText(AccountMatchSignalsDTO signals) {
        return (bounded(signals.title(), 512) + " " + bounded(signals.summary(), 1000)
                + " " + bounded(signals.bodyExcerpt(), 4000)).toLowerCase(Locale.ROOT);
    }

    private String bounded(String value, int limit) {
        return value == null ? "" : value.substring(0, Math.min(value.length(), limit));
    }

    private boolean containsTopic(String content, String topic) {
        return topic != null && topic.strip().length() >= 2
                && content.contains(topic.strip().toLowerCase(Locale.ROOT));
    }

    /**
     * 原冻结受众或风格的有限字面词，用于数据库候选排序而非权限过滤。
     *
     * @param value 本次受众或写作风格
     * @param limit 不超过四项
     * @return 有界匹配词
     */
    public List<String> preferenceTerms(String value, int limit) {
        if (limit < 1 || limit > 4) throw new IllegalArgumentException("invalid preference term limit");
        return terms(value, "").stream().limit(limit).toList();
    }

    /**
     * 解释精确定稿、原冻结目标和账号摘要的字面关系；不足时提示核对而不宣称冲突。
     *
     * @param account 有界账号画像摘要
     * @param signals 当前成品的有界字面信号
     * @param contentTerms 实际成品的有限主题词
     * @return 有界理由；资格和可发送性由 publish 另行判定
     */
    public List<String> contentReasons(PlatformAccountSummaryDTO account,
                                       AccountMatchSignalsDTO signals, List<String> contentTerms) {
        List<String> reasons = new ArrayList<>();
        String directions = (String.join(" ", account.topicPreview()) + " "
                + bounded(account.domainSummary(), 128) + " " + bounded(account.positioningSummary(), 160))
                .toLowerCase(Locale.ROOT);
        String content = contentText(signals);
        String audience = account.audienceSummary().toLowerCase(Locale.ROOT);
        String style = account.writingStyleSummary().toLowerCase(Locale.ROOT);
        if (containsTopic(content, account.domainSummary())
                || account.topicPreview().stream().anyMatch(topic -> containsTopic(content, topic))
                || contentTerms.stream().anyMatch(directions::contains)) {
            reasons.add("成品主题与账号方向有字面关联");
        }
        var audienceTerms = preferenceTerms(signals.audience(), 4);
        if (!audienceTerms.isEmpty()) {
            reasons.add(audienceTerms.stream().anyMatch(audience::contains)
                    ? "本次目标受众与账号受众描述有字面关联"
                    : "本次目标受众与账号摘要未见字面重合，请核对");
        }
        var styleTerms = preferenceTerms(signals.writingStyle(), 2);
        if (!styleTerms.isEmpty() && styleTerms.stream().anyMatch(style::contains)) {
            reasons.add("本次表达手法与账号画像有字面关联");
        }
        String target = String.join(" ", signals.targetTopics()).toLowerCase(Locale.ROOT);
        if (!target.isBlank() && !signals.bodyExcerpt().isBlank()
                && signals.targetTopics().stream().noneMatch(topic -> containsTopic(content, topic))
                && terms(target, "").stream().noneMatch(contentTerms::contains)) {
            reasons.add("定稿与原目标方向未见字面重合，请人工核对");
        }
        if (signals.bodyExcerpt().length() >= 60 && !terms(signals.title(), signals.summary()).isEmpty()
                && terms(signals.bodyExcerpt(), "").stream()
                    .noneMatch(terms(signals.title(), signals.summary())::contains)) {
            reasons.add("标题摘要与正文未见字面重合，请人工核对");
        }
        if (reasons.isEmpty()) {
            reasons.add(account.configuredProfileDimensions() == 0
                    ? "账号画像尚不完整，请自行核对受众与定位" : "成品与账号定位需由你进一步核对");
        }
        return List.copyOf(reasons);
    }

    /**
     * 解释主题词与账号公开摘要的匹配，不把相关性当平台资格或事实审核。
     *
     * @param account 账号 Owner 提供的有界画像摘要
     * @param terms 当前来源或成品的主题词
     * @return 简短理由，无匹配时明确提醒核对定位
     */
    public List<String> reasons(PlatformAccountSummaryDTO account, List<String> terms) {
        List<String> reasons = new ArrayList<>();
        String directions = String.join(" ", account.topicPreview()).toLowerCase(Locale.ROOT);
        String audience = account.audienceSummary().toLowerCase(Locale.ROOT);
        if (terms.stream().anyMatch(directions::contains)) {
            reasons.add("内容主题与账号方向相关");
        }
        if (terms.stream().anyMatch(audience::contains)) {
            reasons.add("内容主题与账号受众描述相关");
        }
        if (reasons.isEmpty()) {
            reasons.add(account.configuredProfileDimensions() == 0
                    ? "账号画像尚不完整，请自行核对受众与定位" : "账号方向需由你进一步核对");
        }
        return List.copyOf(reasons);
    }
}
