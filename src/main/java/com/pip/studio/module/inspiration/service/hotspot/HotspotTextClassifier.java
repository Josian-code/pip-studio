package com.pip.studio.module.inspiration.service.hotspot;

import cn.hutool.crypto.digest.DigestUtil;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import cn.hutool.dfa.WordTree;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustry;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 使用数据库行业词库分类；复用 Hutool DFA，不逐条编译正则或访问数据库。 */
@Service
public class HotspotTextClassifier {
    /** 未匹配内容的保留行业标识，不作为可删除的运营规则。 */
    public static final String FALLBACK_INDUSTRY_KEY = "other";
    /** 标题/摘要安全读取长度，防止超长采集正文占用分类资源。 */
    private static final int MAX_TEXT_LENGTH = 20_000;

    /** 最多复用两套按实际词库内容寻址的纯计算结果，不缓存数据库配置事实。 */
    private final Cache<List<Rule>, CompiledRules> compiledCache = Caffeine.newBuilder().maximumSize(2).build();
    /** 单套词库的文本计算缓存预算，约四 MiB，包含输入和匹配输出的保守估算。 */
    private static final long CLASSIFICATION_CACHE_BYTES = 4L * 1024 * 1024;

    /** 每批仍读取当前词库；内容相同复用编译结果，任一规则变化立即产生新版本。 */
    public CompiledRules compile(Collection<TbInspirationIndustry> industries) {
        List<Rule> rules = industries.stream()
                .filter(row -> "content".equals(row.getClassificationScope()) && "active".equals(row.getLifecycleStatus()))
                .sorted(Comparator.comparing(TbInspirationIndustry::getIndustryKey))
                .map(row -> new Rule(row.getIndustryKey(), row.getIndustryName(),
                        row.getMatchWeight() == null ? 0 : row.getMatchWeight(),
                        words(row.getKeywordJson()), words(row.getNegativeKeywordJson()),
                        words(row.getAmbiguousTermsJson())))
                .toList();
        return compiledCache.get(rules, this::compileRules);
    }

    private CompiledRules compileRules(List<Rule> rules) {
        WordTree tree = new WordTree().setCharFilter(character -> true);
        rules.forEach(rule -> {
            tree.addWords(rule.keywords());
            tree.addWords(rule.excluded());
        });
        String version = "dictionary-" + DigestUtil.sha256Hex(JsonPayloads.toJsonString(rules)).substring(0, 16);
        return new CompiledRules(rules, tree, version);
    }

    private static Set<String> words(String json) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        JsonPayloads.parseTextArray(json).forEach(word -> result.add(word.trim().toLowerCase(Locale.ROOT)));
        result.remove("");
        return result;
    }

    /** 单批不可变词库，正式采集和管理台样例试分类共用。 */
    public static final class CompiledRules {
        private final List<Rule> rules;
        private final WordTree tree;
        private final String version;
        private final Cache<TextInput, List<IndustryMatch>> matchesCache = Caffeine.newBuilder()
                .maximumWeight(CLASSIFICATION_CACHE_BYTES)
                .weigher((TextInput input, List<IndustryMatch> matches) ->
                        256 + 2 * (input.title().length() + input.summary().length() + input.defaultKey().length())
                                + matches.size() * 256)
                .build();

        private CompiledRules(List<Rule> rules, WordTree tree, String version) {
            this.rules = rules;
            this.tree = tree;
            this.version = version;
        }

        /** 返回当前词库展示名；未知行业不伪装成固定行业。 */
        public String industryName(String key) {
            String normalized = normalizeIndustryKey(key);
            return rules.stream().filter(rule -> rule.key().equals(normalized))
                    .map(Rule::name).findFirst().orElse("");
        }

        /** 按规则分、同分优先级、稳定标识排序；排除词优先，歧义词不能独立触发分类。 */
        public List<IndustryMatch> classify(String title, String summary, String defaultIndustryKey) {
            TextInput input = new TextInput(boundedText(title), boundedText(summary), normalizeIndustryKey(defaultIndustryKey));
            return matchesCache.get(input, value -> classifyUncached(value.title(), value.summary(), value.defaultKey()));
        }

        private List<IndustryMatch> classifyUncached(String title, String summary, String defaultIndustryKey) {
            Set<String> titleWords = matches(title);
            Set<String> summaryWords = matches(summary);
            List<IndustryMatch> result = new ArrayList<>();
            for (Rule rule : rules) {
                if (rule.excluded().stream().anyMatch(word -> titleWords.contains(word) || summaryWords.contains(word))) continue;
                List<String> titleHits = rule.keywords().stream().filter(titleWords::contains).toList();
                List<String> summaryHits = rule.keywords().stream().filter(summaryWords::contains).toList();
                LinkedHashSet<String> hitWords = new LinkedHashSet<>(titleHits);
                hitWords.addAll(summaryHits);
                boolean strong = hitWords.stream().anyMatch(word -> !rule.ambiguous().contains(word));
                BigDecimal score = strong ? confidence(titleHits.size(), summaryHits.size()) : BigDecimal.ZERO;
                String evidence = "keyword:" + rule.key();
                if (rule.key().equals(normalizeIndustryKey(defaultIndustryKey)) && score.compareTo(new BigDecimal("0.62")) < 0) {
                    score = new BigDecimal("0.62");
                    evidence = "source_default";
                }
                if (score.signum() > 0) {
                    result.add(new IndustryMatch(rule.key(), rule.name(), score, evidence, version, List.copyOf(hitWords)));
                }
            }
            if (result.isEmpty() && !industryName(FALLBACK_INDUSTRY_KEY).isEmpty()) {
                result.add(new IndustryMatch(FALLBACK_INDUSTRY_KEY, industryName(FALLBACK_INDUSTRY_KEY),
                        new BigDecimal("0.10"), "fallback", version, List.of()));
            }
            result.sort(Comparator.comparing(IndustryMatch::confidence).reversed()
                    .thenComparing(Comparator.comparingInt((IndustryMatch match) -> rules.stream()
                            .filter(rule -> rule.key().equals(match.industryKey())).findFirst().orElseThrow().priority()).reversed())
                    .thenComparing(IndustryMatch::industryKey));
            return List.copyOf(result);
        }

        private Set<String> matches(String value) {
            String text = JsonPayloads.valueOrEmpty(value);
            text = text.substring(0, Math.min(text.length(), MAX_TEXT_LENGTH)).toLowerCase(Locale.ROOT);
            Set<String> result = new LinkedHashSet<>();
            for (var word : tree.matchAllWords(text, -1, true, true)) {
                String keyword = word.getWord();
                // 英文按词边界匹配，避免 ai 命中 daily；中文继续按词库字面匹配。
                if (keyword.chars().allMatch(character -> character < 128)
                        && (asciiLetterOrDigit(text, word.getStartIndex() - 1)
                        || asciiLetterOrDigit(text, word.getEndIndex() + 1))) continue;
                result.add(keyword);
            }
            return result;
        }
    }

    private static String boundedText(String value) {
        String text = JsonPayloads.valueOrEmpty(value);
        return text.substring(0, Math.min(text.length(), MAX_TEXT_LENGTH));
    }

    private record TextInput(String title, String summary, String defaultKey) { }

    private static boolean asciiLetterOrDigit(String value, int index) {
        if (index < 0 || index >= value.length()) return false;
        char character = value.charAt(index);
        return character >= 'a' && character <= 'z' || character >= '0' && character <= '9';
    }

    private static String normalizeIndustryKey(String value) {
        String key = JsonPayloads.valueOrEmpty(value).trim().toLowerCase(Locale.ROOT).replace('-', '_');
        return Set.of("其它", "未分类", "其他").contains(key) ? FALLBACK_INDUSTRY_KEY : key;
    }

    private static BigDecimal confidence(int titleHits, int summaryHits) {
        int total = titleHits + summaryHits;
        return new BigDecimal(total >= 4 ? "0.96" : total == 3 ? "0.94" : total == 2 ? "0.92"
                : titleHits > 0 ? "0.82" : "0.58");
    }

    /** 分类证据只包含命中词，不保存样例原文。 */
    public record IndustryMatch(String industryKey, String industryName, BigDecimal confidence,
                                String evidence, String classifierVersion, List<String> matchedKeywords) { }

    private record Rule(String key, String name, int priority, Set<String> keywords,
                        Set<String> excluded, Set<String> ambiguous) { }
}
