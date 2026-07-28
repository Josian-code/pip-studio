package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Feed 上游结构错误的保守修复器。只处理重复条目边界，其他 XML 错误继续交给 ROME 诊断。
 */
final class HotspotFeedStructureHealer {

    /**
     * 部分手写 RSS 会把条目结束标签错写为新的 item 开标签，形成连续两个空开标签。
     */
    private static final Pattern REPEATED_RSS_ITEM_OPEN_PATTERN = Pattern.compile(
            "(?is)<item\\s*>\\s*(?=<item(?:\\s|>))"
    );
    /**
     * Atom 来源的同类 entry 边界错误。
     */
    private static final Pattern REPEATED_ATOM_ENTRY_OPEN_PATTERN = Pattern.compile(
            "(?is)<entry\\s*>\\s*(?=<entry(?:\\s|>))"
    );
    /**
     * title 和 id 是纯文本节点；部分静态 Feed 会直接写入裸小于号。
     */
    private static final Pattern TEXT_ONLY_ELEMENT_PATTERN = Pattern.compile(
            "(?is)<(title|id)>(.*?)</\\1>"
    );
    /**
     * 节点内部存在合法 XML 标记时不执行文本修复，避免破坏 CDATA 或扩展内容。
     */
    private static final Pattern XML_MARKUP_PATTERN = Pattern.compile(
            "(?is)<(?:!\\[CDATA\\[|\\?|/?[A-Za-z_][\\w.-]*(?::[A-Za-z_][\\w.-]*)?(?:\\s|/?>))"
    );
    /**
     * CDATA、注释和处理指令不属于可转义文本，即使内容同时包含连续小于号也必须原样保留。
     */
    private static final Pattern XML_NON_ELEMENT_MARKUP_PATTERN = Pattern.compile(
            "(?is)<(?:!\\[CDATA\\[|!--|\\?)"
    );
    /**
     * 部分 Hugo 静态 Feed 把 CDATA 起始标记错误编码为文本实体，但结束标记仍是 XML 标记。
     * 仅修复 description、summary 和 content 节点的完整成对结构，避免修改普通正文文本。
     */
    private static final Pattern ENCODED_CDATA_ELEMENT_PATTERN = Pattern.compile(
            "(?is)<(description|summary|content(?::encoded)?)(\\b[^>]*)>\\s*&lt;!\\[CDATA\\[(.*?)]]>\\s*</\\1>"
    );
    /**
     * 合法 XML 实体。仅在普通 XML 文本与属性中保留，CDATA、注释和处理指令内的 & 原样保留。
     */
    private static final Pattern XML_ENTITY_PATTERN = Pattern.compile(
            "(?:amp|lt|gt|quot|apos|#\\d+|#x[0-9A-Fa-f]+);"
    );

    private HotspotFeedStructureHealer() {
    }

    /**
     * 修复明确可判定的重复条目边界。
     *
     * @param xml 原始 Feed XML
     * @return 修复后的 XML；没有命中时原样返回
     */
    static String heal(String xml) {
        String source = sanitizeInvalidXmlCharacters(xml);
        source = repairEncodedCdataElements(source);
        String healed = REPEATED_RSS_ITEM_OPEN_PATTERN.matcher(source)
                .replaceAll("</item>\n");
        healed = REPEATED_ATOM_ENTRY_OPEN_PATTERN.matcher(healed)
                .replaceAll("</entry>\n");
        healed = escapeBareLessThanInTextOnlyElements(healed);
        return escapeBareAmpersandsOutsideProtectedBlocks(healed);
    }

    /**
     * 删除 XML 1.0 不允许的控制字符。Feed 内容来自第三方，必须在进入两个解析引擎前统一处理。
     */
    static String sanitizeInvalidXmlCharacters(String value) {
        String source = JsonPayloads.valueOrEmpty(value);
        StringBuilder sanitized = null;
        for (int offset = 0; offset < source.length(); ) {
            int codePoint = source.codePointAt(offset);
            if (isValidXmlCodePoint(codePoint)) {
                if (sanitized != null) {
                    sanitized.appendCodePoint(codePoint);
                }
            } else {
                if (sanitized == null) {
                    sanitized = new StringBuilder(source.length());
                    sanitized.append(source, 0, offset);
                }
            }
            offset += Character.charCount(codePoint);
        }
        return sanitized == null ? source : sanitized.toString();
    }

    private static boolean isValidXmlCodePoint(int codePoint) {
        return codePoint == 0x9
                || codePoint == 0xA
                || codePoint == 0xD
                || (codePoint >= 0x20 && codePoint <= 0xD7FF)
                || (codePoint >= 0xE000 && codePoint <= 0xFFFD)
                || (codePoint >= 0x10000 && codePoint <= 0x10FFFF);
    }

    private static String repairEncodedCdataElements(String xml) {
        Matcher matcher = ENCODED_CDATA_ELEMENT_PATTERN.matcher(xml);
        StringBuffer result = new StringBuffer(xml.length());
        while (matcher.find()) {
            String replacement = "<" + matcher.group(1) + matcher.group(2) + "><![CDATA["
                    + matcher.group(3) + "]]></" + matcher.group(1) + ">";
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static String escapeBareLessThanInTextOnlyElements(String xml) {
        Matcher matcher = TEXT_ONLY_ELEMENT_PATTERN.matcher(xml);
        StringBuffer result = new StringBuffer(xml.length());
        while (matcher.find()) {
            String content = matcher.group(2);
            boolean repeatedLessThan = content.contains("<<");
            if (!content.contains("<")
                    || XML_NON_ELEMENT_MARKUP_PATTERN.matcher(content).find()
                    || (!repeatedLessThan && XML_MARKUP_PATTERN.matcher(content).find())) {
                matcher.appendReplacement(result, Matcher.quoteReplacement(matcher.group()));
                continue;
            }
            String replacement = "<" + matcher.group(1) + ">"
                    + content.replace("<", "&lt;")
                    + "</" + matcher.group(1) + ">";
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static String escapeBareAmpersandsOutsideProtectedBlocks(String xml) {
        StringBuilder result = new StringBuilder(xml.length());
        for (int index = 0; index < xml.length(); ) {
            int protectedEnd = protectedBlockEnd(xml, index);
            if (protectedEnd > index) {
                result.append(xml, index, protectedEnd);
                index = protectedEnd;
                continue;
            }
            char current = xml.charAt(index);
            if (current == '&') {
                Matcher entity = XML_ENTITY_PATTERN.matcher(xml);
                entity.region(index + 1, xml.length());
                if (entity.lookingAt()) {
                    result.append('&');
                } else {
                    result.append("&amp;");
                }
            } else {
                result.append(current);
            }
            index++;
        }
        return result.toString();
    }

    private static int protectedBlockEnd(String xml, int index) {
        String terminator;
        if (xml.startsWith("<![CDATA[", index)) {
            terminator = "]]>";
        } else if (xml.startsWith("<!--", index)) {
            terminator = "-->";
        } else if (xml.startsWith("<?", index)) {
            terminator = "?>";
        } else {
            return -1;
        }
        int end = xml.indexOf(terminator, index + terminator.length());
        return end < 0 ? xml.length() : end + terminator.length();
    }
}
