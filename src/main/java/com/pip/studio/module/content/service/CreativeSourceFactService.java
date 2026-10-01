package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.module.content.model.dto.CreativeSourceConflictDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceEvidenceDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceFactDTO;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 对已读取的有限纯文本做确定性的事实候选提取。
 *
 * <p>这里只负责发现“可能冲突”的数字、日期、金额和比例，不把正则结果当成事实核验。
 * 模型、OCR、网页全文理解和版权判断不属于这个 Owner。</p>
 */
@Service
public class CreativeSourceFactService {
    private static final int MAX_FACTS = 200;
    private static final int MAX_CONFLICTS = 50;
    private static final Pattern DATE = Pattern.compile(
            "(?<!\\d)(?:19|20)\\d{2}(?:年|[-/]\\d{1,2})(?:\\d{1,2}(?:月|[-/]\\d{1,2}(?:日)?)?)?");
    private static final Pattern RATIO = Pattern.compile("(?<![\\w.])\\d+(?:\\.\\d+)?\\s*[%％](?![\\w])");
    private static final Pattern AMOUNT = Pattern.compile(
            "(?<![\\w.])\\d+(?:\\.\\d+)?\\s*(?:万亿|亿元|万元|亿|万|元|美元|人民币)(?![\\w])");
    private static final Pattern NUMBER = Pattern.compile("(?<![\\w.])\\d+(?:\\.\\d+)?(?![\\w])");

    public Analysis analyze(List<CreativeSourceEvidenceDTO> sources) {
        List<CreativeSourceFactDTO> facts = new ArrayList<>();
        if (sources != null) {
            for (var source : sources) {
                if (source == null || source.fragments() == null) continue;
                for (var fragment : source.fragments()) {
                    extract(source.ordinal(), fragment, facts);
                    if (facts.size() >= MAX_FACTS) break;
                }
                if (facts.size() >= MAX_FACTS) break;
            }
        }
        facts.sort(Comparator.comparingInt(CreativeSourceFactDTO::sourceOrdinal)
                .thenComparingInt(CreativeSourceFactDTO::start));
        return new Analysis(List.copyOf(facts), conflicts(facts));
    }

    private void extract(int ordinal, CreativeSourceEvidenceDTO.TextFragment fragment,
                         List<CreativeSourceFactDTO> output) {
        String text = fragment.text() == null ? "" : fragment.text();
        if (text.isBlank()) return;
        List<Match> matches = new ArrayList<>();
        collect(text, DATE, "date", matches);
        collect(text, RATIO, "ratio", matches);
        collect(text, AMOUNT, "amount", matches);
        collect(text, NUMBER, "number", matches);
        matches.sort(Comparator.comparingInt(Match::start).thenComparingInt(m -> -m.value().length()));
        int lastEnd = -1;
        for (var match : matches) {
            if (match.start() < lastEnd || output.size() >= MAX_FACTS) continue;
            lastEnd = match.end();
            String value = match.value().strip();
            String key = factKey(text, match.start(), match.end(), match.type());
            output.add(new CreativeSourceFactDTO(ordinal, match.type(), key, value,
                    normalizeValue(value, match.type()), fragment.start() + match.start(),
                    fragment.start() + match.end(), evidence(text, match.start(), match.end())));
        }
    }

    private void collect(String text, Pattern pattern, String type, List<Match> output) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) output.add(new Match(type, matcher.start(), matcher.end(), matcher.group()));
    }

    private List<CreativeSourceConflictDTO> conflicts(List<CreativeSourceFactDTO> facts) {
        Map<String, List<CreativeSourceFactDTO>> groups = new LinkedHashMap<>();
        for (var fact : facts) {
            groups.computeIfAbsent(fact.factType() + "|" + fact.factKey(), ignored -> new ArrayList<>()).add(fact);
        }
        List<CreativeSourceConflictDTO> result = new ArrayList<>();
        for (var entry : groups.entrySet()) {
            var distinct = new LinkedHashMap<String, CreativeSourceFactDTO>();
            var sourceOrdinals = new LinkedHashSet<Integer>();
            for (var fact : entry.getValue()) {
                sourceOrdinals.add(fact.sourceOrdinal());
                distinct.putIfAbsent(fact.normalizedValue(), fact);
            }
            if (sourceOrdinals.size() < 2 || distinct.size() < 2) continue;
            var first = entry.getValue().getFirst();
            var alternatives = distinct.values().stream()
                    .map(fact -> new CreativeSourceConflictDTO.Alternative(fact.sourceOrdinal(), fact.value(),
                            fact.start(), fact.end(), fact.evidenceText()))
                    .toList();
            String conflictKey = DigestUtil.sha256Hex(entry.getKey() + "|" +
                    alternatives.stream().map(item -> item.sourceOrdinal() + ":" + item.value()).toList());
            result.add(new CreativeSourceConflictDTO(conflictKey, first.factType(), first.factKey(), alternatives));
            if (result.size() >= MAX_CONFLICTS) break;
        }
        return List.copyOf(result);
    }

    private String factKey(String text, int start, int end, String type) {
        int boundary = Math.max(Math.max(text.lastIndexOf('。', start), text.lastIndexOf('\n', start)),
                Math.max(text.lastIndexOf('，', start), text.lastIndexOf(',', start)));
        String prefix = text.substring(Math.max(0, boundary + 1), start)
                .replaceAll("\\d", "").replaceAll("\\s+", " ").strip();
        if (prefix.length() > 48) prefix = prefix.substring(Math.max(0, prefix.length() - 48));
        return prefix.isBlank() ? type : prefix.toLowerCase(Locale.ROOT);
    }

    private String evidence(String text, int start, int end) {
        int from = Math.max(0, start - 40);
        int to = Math.min(text.length(), end + 40);
        return text.substring(from, to).strip();
    }

    private String normalizeValue(String value, String type) {
        String normalized = value.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        if ("ratio".equals(type)) normalized = normalized.replace('％', '%');
        return normalized;
    }

    private record Match(String type, int start, int end, String value) {
    }

    public record Analysis(List<CreativeSourceFactDTO> facts, List<CreativeSourceConflictDTO> conflicts) {
        public Analysis {
            facts = facts == null ? List.of() : List.copyOf(facts);
            conflicts = conflicts == null ? List.of() : List.copyOf(conflicts);
        }
    }
}
