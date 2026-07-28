package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.filter.ElementFilter;
import org.jdom2.input.SAXBuilder;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

import java.io.StringReader;
import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * 删除会触发 ROME 扩展模块异常日志的无效 Media RSS 和 iTunes 元数据。
 */
final class HotspotRomeModuleSanitizer {

    private static final String MEDIA_RSS_NAMESPACE = "http://search.yahoo.com/mrss/";
    private static final Namespace MEDIA_NAMESPACE = Namespace.getNamespace(MEDIA_RSS_NAMESPACE);
    private static final String ITUNES_NAMESPACE = "http://www.itunes.com/dtds/podcast-1.0.dtd";
    private static final Namespace ITUNES_NAMESPACE_VALUE = Namespace.getNamespace(ITUNES_NAMESPACE);
    private static final Pattern MEDIA_FILE_SIZE_PATTERN = Pattern.compile(
            "(?i)(?:\\d+|[\\d,.]+[TGMK]?B)"
    );
    private static final Pattern ITUNES_DURATION_PATTERN = Pattern.compile(
            "\\d+(?::\\d+){0,2}(?:\\.\\d+)?"
    );
    private static final Set<String> ITUNES_INTEGER_ELEMENTS = Set.of(
            "order",
            "season",
            "episode"
    );
    private static final ErrorHandler SILENT_FAIL_FAST_ERROR_HANDLER = new ErrorHandler() {
        @Override
        public void warning(SAXParseException exception) {
            // 预清洗失败时由主 Feed 解析器继续处理，不在控制台重复输出解析器诊断。
        }

        @Override
        public void error(SAXParseException exception) throws SAXException {
            throw exception;
        }

        @Override
        public void fatalError(SAXParseException exception) throws SAXException {
            throw exception;
        }
    };

    private HotspotRomeModuleSanitizer() {
    }

    static SanitizedXml sanitize(String xml) {
        String source = JsonPayloads.valueOrEmpty(xml);
        if (!source.contains(MEDIA_RSS_NAMESPACE) && !source.contains(ITUNES_NAMESPACE)) {
            return SanitizedXml.unchanged(source);
        }
        try {
            SAXBuilder builder = secureBuilder();
            Document document = builder.build(new StringReader(source));
            List<Element> invalidNodes = invalidNodes(document);
            invalidNodes.forEach(Element::detach);
            int repairCount = invalidNodes.size()
                    + sanitizeMediaContentAttributes(document)
                    + sanitizeItunesElements(document);
            if (repairCount <= 0) {
                return SanitizedXml.unchanged(source);
            }
            String sanitized = new XMLOutputter(
                    Format.getRawFormat().setOmitDeclaration(true)
            ).outputString(document);
            return new SanitizedXml(sanitized, repairCount);
        } catch (Exception ignored) {
            return SanitizedXml.unchanged(source);
        }
    }

    private static SAXBuilder secureBuilder() {
        SAXBuilder builder = new SAXBuilder();
        builder.setErrorHandler(SILENT_FAIL_FAST_ERROR_HANDLER);
        builder.setExpandEntities(false);
        builder.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        builder.setFeature("http://xml.org/sax/features/external-general-entities", false);
        builder.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        builder.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        return builder;
    }

    private static List<Element> invalidNodes(Document document) {
        ArrayList<Element> result = new ArrayList<>();
        for (Element element : document.getDescendants(new ElementFilter(MEDIA_NAMESPACE))) {
            String name = element.getName();
            if ("content".equals(name) && !hasValidContentReference(element)) {
                result.add(element);
            } else if (("thumbnail".equals(name) || "player".equals(name))
                    && !validUri(element.getAttributeValue("url"))) {
                result.add(element);
            }
        }
        return List.copyOf(result);
    }

    private static int sanitizeMediaContentAttributes(Document document) {
        int repairs = 0;
        for (Element element : document.getDescendants(new ElementFilter(MEDIA_NAMESPACE))) {
            if (!"content".equals(element.getName())) {
                continue;
            }
            repairs += removeInvalidAttribute(element, "channels", HotspotRomeModuleSanitizer::validInteger);
            repairs += removeInvalidAttribute(element, "bitrate", HotspotRomeModuleSanitizer::validFloat);
            repairs += removeInvalidAttribute(element, "duration", HotspotRomeModuleSanitizer::validLong);
            repairs += removeInvalidAttribute(element, "fileSize", HotspotRomeModuleSanitizer::validFileSize);
            repairs += removeInvalidAttribute(element, "framerate", HotspotRomeModuleSanitizer::validFloat);
            repairs += removeInvalidAttribute(element, "height", HotspotRomeModuleSanitizer::validInteger);
            repairs += removeInvalidAttribute(element, "samplingrate", HotspotRomeModuleSanitizer::validFloat);
            repairs += removeInvalidAttribute(element, "width", HotspotRomeModuleSanitizer::validInteger);
        }
        return repairs;
    }

    private static int sanitizeItunesElements(Document document) {
        ArrayList<Element> invalidElements = new ArrayList<>();
        for (Element element : document.getDescendants(new ElementFilter(ITUNES_NAMESPACE_VALUE))) {
            String name = element.getName();
            if ("image".equals(name) && !validUrl(element.getAttributeValue("href"))) {
                invalidElements.add(element);
            } else if ("duration".equals(name)
                    && !ITUNES_DURATION_PATTERN.matcher(element.getTextTrim()).matches()) {
                invalidElements.add(element);
            } else if (ITUNES_INTEGER_ELEMENTS.contains(name) && !validInteger(element.getTextTrim())) {
                invalidElements.add(element);
            }
        }
        invalidElements.forEach(Element::detach);
        return invalidElements.size();
    }

    private static int removeInvalidAttribute(
            Element element,
            String attributeName,
            Predicate<String> validator
    ) {
        String value = element.getAttributeValue(attributeName);
        if (value == null || validator.test(value)) {
            return 0;
        }
        element.removeAttribute(attributeName);
        return 1;
    }

    private static boolean hasValidContentReference(Element content) {
        if (validUri(content.getAttributeValue("url"))) {
            return true;
        }
        Element player = content.getChild("player", MEDIA_NAMESPACE);
        return player != null && validUri(player.getAttributeValue("url"));
    }

    private static boolean validUri(String value) {
        String text = JsonPayloads.valueOrEmpty(value).strip();
        if (text.isBlank()) {
            return false;
        }
        try {
            return URI.create(text).getScheme() != null || !text.startsWith(":");
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static boolean validUrl(String value) {
        String text = JsonPayloads.valueOrEmpty(value).strip();
        if (text.isBlank()) {
            return false;
        }
        try {
            URI.create(text).toURL();
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean validInteger(String value) {
        try {
            Integer.valueOf(JsonPayloads.valueOrEmpty(value).strip());
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean validLong(String value) {
        try {
            Long.valueOf(JsonPayloads.valueOrEmpty(value).strip());
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean validFloat(String value) {
        try {
            Float.valueOf(JsonPayloads.valueOrEmpty(value).strip());
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean validFileSize(String value) {
        String text = JsonPayloads.valueOrEmpty(value).replaceAll("\\s", "");
        if (!MEDIA_FILE_SIZE_PATTERN.matcher(text).matches()) {
            return false;
        }
        try {
            String number = text.replaceFirst("(?i)[TGMK]?B$", "").replace(',', '.');
            new BigDecimal(number);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    record SanitizedXml(String xml, int removedNodeCount) {

        SanitizedXml {
            xml = JsonPayloads.valueOrEmpty(xml);
            removedNodeCount = Math.max(0, removedNodeCount);
        }

        private static SanitizedXml unchanged(String xml) {
            return new SanitizedXml(xml, 0);
        }

        boolean changed() {
            return removedNodeCount > 0;
        }
    }
}
