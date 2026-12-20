package com.pip.studio.module.content.service;

import com.pip.studio.module.content.model.dto.CreativeArticleOutputDTO;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** 引文定位与事实判断分开。只提示需要回看原文的差异，保留成稿和证据。 */
final class ArticleEvidenceReview {
    private static final Pattern SCOPE = Pattern.compile("全部|所有|全市|全国|全省|每天|每日|每周[一二三四五六日天]|周[一二三四五六日天]|一律|永久|不限|免费|(?<![0-9])[0-9]{1,2}[:：][0-9]{2}(?![0-9])");
    private static final Pattern QUALIFIER = Pattern.compile("预计|拟于|计划于|有望|可能|尚未|暂未|不含|仅限|仅在|仅周[一二三四五六日天]|试行|暂定");
    private ArticleEvidenceReview() { }

    static CreativeArticleOutputDTO review(CreativeArticleOutputDTO output, List<String> required, List<String> avoidTerms) {
        var notes = new ArrayList<>(output.verificationNotes());
        if (output.factReferences() != null) {
            for (var ref : output.factReferences()) {
                if (notes.size() >= 20) break;
                var tokens = SCOPE.matcher(ref.excerpt().replace('：', ':')).results()
                        .map(java.util.regex.MatchResult::group).collect(java.util.stream.Collectors.toSet());
                var matcher = SCOPE.matcher(ref.claim());
                while (matcher.find()) {
                    String token = matcher.group();
                    if (!tokens.contains(token.replace('：', ':'))) {
                        String warning = "来源 " + (ref.sourceOrdinal() + 1) + " 的引文未提到“" + token
                                + "”，请核对“" + snippet(ref.claim()) + "”的范围或时间。";
                        if (!notes.contains(warning)) notes.add(warning);
                        break;
                    }
                }
                if (notes.size() >= 20) break;
                var boundary = QUALIFIER.matcher(ref.excerpt());
                while (boundary.find()) {
                    if (ref.claim().contains(boundary.group())) continue;
                    String warning = "来源 " + (ref.sourceOrdinal() + 1) + " 有“" + boundary.group()
                            + "”的限定，请核对“" + snippet(ref.claim()) + "”是否说得过满。";
                    if (!notes.contains(warning)) notes.add(warning);
                    break;
                }
            }
        }
        if (required != null) {
            for (var item : required) {
                if (notes.size() >= 20) break;
                if (!item.isBlank() && !output.markdown().contains(item)) {
                    String warning = "正文未逐字出现“" + snippet(item) + "”，请核对是否保留原意。";
                    if (!notes.contains(warning)) notes.add(warning);
                }
            }
        }
        if (avoidTerms != null && !avoidTerms.isEmpty()) {
            String title = output.title().toLowerCase(Locale.ROOT);
            String body = output.markdown().toLowerCase(Locale.ROOT);
            for (var term : avoidTerms) {
                if (notes.size() >= 20) break;
                String key = term.strip().toLowerCase(Locale.ROOT);
                if (key.isEmpty() || !title.contains(key) && !body.contains(key)) continue;
                String where = title.contains(key) ? "标题" : "正文";
                String warning = where + "出现本次要求避开的“" + snippet(term) + "”，请核对原句。";
                if (!notes.contains(warning)) notes.add(warning);
            }
        }
        return new CreativeArticleOutputDTO(output.schemaVersion(), output.contentType(), output.title(),
                output.markdown(), output.sourceThinking(), List.copyOf(notes), output.factReferences());
    }

    private static String snippet(String text) {
        return text.codePointCount(0, text.length()) <= 55 ? text : text.substring(0, text.offsetByCodePoints(0, 55)) + "…";
    }
}
