package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentEditSelectionDTO;
import com.pip.studio.module.content.model.dto.ContentEditTextRangeDTO;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** 中立图文的版本化文本选区补丁；不拥有作品版本、费用或候选采用事实。 */
@Service
public class ContentTextSelectionPatchService {
    /** 选区路径沿 doc/content 下标逐层定位，深度受富文本 Schema 上限约束。 */
    private static final int MAX_PATH_DEPTH = 32;
    /** 单次替换不能超过整份富文本的 UTF-16 正文上限。 */
    private static final int MAX_REPLACEMENT_CHARS = 200_000;

    private final ContentDocumentService documents;

    public ContentTextSelectionPatchService(ContentDocumentService documents) {
        this.documents = documents;
    }

    /** 插入定位在原选区结束处；零宽光标无需伪造选中文字，原段落和 marks 保持不变。 */
    public ContentDocumentDTO apply(ContentDocumentDTO original, ContentEditSelectionDTO selection,
            String replacement, String operation) {
        if (operation == null || "replace".equals(operation)) return replace(original, selection, replacement);
        if (!"insertAfter".equals(operation) || selection == null || selection.selectedText() == null)
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        if (!selection.selectedText().isEmpty()) replace(original, selection, selection.selectedText());
        if (selection.selectionVersion() == null) {
            if (selection.range() != null || selection.path() == null || selection.startOffset() == null
                    || selection.endOffset() == null || selection.selectedText().isEmpty()
                        && !selection.startOffset().equals(selection.endOffset())) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            return replaceNode(original, selection.path(), selection.endOffset(), selection.endOffset(), "", replacement, true);
        }
        var range = selection.range();
        if (selection.selectionVersion() != 2 || range == null || selection.path() != null || selection.startOffset() != null
                || selection.endOffset() != null || selection.selectedText().isEmpty()
                    && (!Objects.equals(range.startChildIndex(), range.endChildIndex())
                        || !Objects.equals(range.startOffset(), range.endOffset()))) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        return replaceRange(original, new ContentEditTextRangeDTO(range.blockPath(), range.endChildIndex(), range.endOffset(),
                range.endChildIndex(), range.endOffset()), "", replacement, true);
    }

    /**
     * 按显式选区版本分派补丁，拒绝混合定位；旧单节点编码和算法保持原语义。
     * @param original 精确已保存正文
     * @param selection 原基线及互斥选区定位
     * @param replacement 用户待审阅的替换文字
     * @return 经原文档 Codec 校验的完整候选
     */
    public ContentDocumentDTO replace(ContentDocumentDTO original, ContentEditSelectionDTO selection,
            String replacement) {
        if (selection == null) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        if (selection.selectionVersion() == null) {
            if (selection.range() != null || selection.path() == null || selection.startOffset() == null
                    || selection.endOffset() == null) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            return replace(original, selection.path(), selection.startOffset(), selection.endOffset(),
                    selection.selectedText(), replacement);
        }
        if (selection.selectionVersion() != 2 || selection.range() == null || selection.path() != null
                || selection.startOffset() != null || selection.endOffset() != null) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        return replaceRange(original, selection.range(), selection.selectedText(), replacement);
    }

    /**
     * 在同一非表格段落内替换连续文本，保留前后缀及所有未选节点，继承共同合法 marks。
     * @param original 精确正文快照
     * @param range 同段落的 UTF-16 范围
     * @param selectedText 必须与原树逐节点拼接结果完全一致
     * @param replacement 替换纯文字，空串表示删除
     * @return 独立完整文档，不修改原树或媒体证据
     */
    public ContentDocumentDTO replaceRange(ContentDocumentDTO original, ContentEditTextRangeDTO range,
            String selectedText, String replacement) {
        return replaceRange(original, range, selectedText, replacement, false);
    }

    private ContentDocumentDTO replaceRange(ContentDocumentDTO original, ContentEditTextRangeDTO range,
            String selectedText, String replacement, boolean insertion) {
        if (original == null || original.contentType() != CreationContentTypeEnum.ARTICLE
                || !List.of(ContentDocumentService.RICH_SCHEMA_VERSION, ContentDocumentService.MEDIA_SCHEMA_VERSION)
                    .contains(original.schemaVersion())
                || range == null || range.blockPath() == null || range.blockPath().isEmpty()
                || range.blockPath().size() > MAX_PATH_DEPTH
                || range.startChildIndex() == null || range.endChildIndex() == null
                || range.startOffset() == null || range.endOffset() == null
                || range.startChildIndex() < 0 || range.endChildIndex() < range.startChildIndex()
                || selectedText == null || !insertion && selectedText.isEmpty() || replacement == null
                || replacement.length() > MAX_REPLACEMENT_CHARS) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        documents.validate(original, false);
        JsonNode tree = original.richText();
        JsonNode block = tree;
        for (Integer index : range.blockPath()) {
            if (List.of("table", "tableRow", "tableCell", "tableHeader").contains(block.path("type").asText())
                    || index == null || index < 0 || !(block.get("content") instanceof ArrayNode children)
                    || index >= children.size()) {
                throw new BusinessException(Code.CONTENT_REVISION_INVALID, "仅支持同一段落内的连续文字选区");
            }
            block = children.get(index);
        }
        if (!"paragraph".equals(block.path("type").asText())) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "仅支持同一段落内的连续文字选区");
        }
        if (insertion && range.startChildIndex() == 0 && range.endChildIndex() == 0 && range.startOffset() == 0
                && range.endOffset() == 0 && (!block.has("content") || block.path("content").isEmpty())) {
            var content = ((ObjectNode) block).putArray("content");
            if (!replacement.isEmpty()) content.addObject().put("type", "text").put("text", replacement);
            return document(original, tree);
        }
        if (!(block.get("content") instanceof ArrayNode children) || range.endChildIndex() >= children.size())
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        var selected = new StringBuilder();
        List<JsonNode> commonMarks = null;
        for (int i = range.startChildIndex(); i <= range.endChildIndex(); i++) {
            var node = children.get(i);
            if (!"text".equals(node.path("type").asText()) || !node.path("text").isTextual()) {
                throw new BusinessException(Code.CONTENT_REVISION_INVALID, "选区不能包含换行、图片或其他非文字节点");
            }
            String text = node.get("text").textValue();
            int from = i == range.startChildIndex() ? range.startOffset() : 0;
            int to = i == range.endChildIndex() ? range.endOffset() : text.length();
            if (from < 0 || to < from || to > text.length() || splitsSurrogate(text, from) || splitsSurrogate(text, to)) {
                throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            }
            if (from == to) continue;
            selected.append(text, from, to);
            var marks = marks(node);
            if (commonMarks == null) commonMarks = new ArrayList<>(marks);
            else commonMarks.retainAll(marks);
        }
        if (!insertion && selected.isEmpty()) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        if (!selected.toString().equals(selectedText)) throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);

        var first = (ObjectNode) children.get(range.startChildIndex());
        var last = (ObjectNode) children.get(range.endChildIndex());
        if (insertion && commonMarks == null) commonMarks = marks(first);
        List<JsonNode> next = new ArrayList<>();
        for (int i = 0; i < range.startChildIndex(); i++) next.add(children.get(i));
        String prefix = first.path("text").asText().substring(0, range.startOffset());
        if (!prefix.isEmpty()) next.add(first.deepCopy().put("text", prefix));
        if (!replacement.isEmpty()) {
            ObjectNode node = first.objectNode().put("type", "text").put("text", replacement);
            if (commonMarks != null && !commonMarks.isEmpty()) {
                var inherited = node.putArray("marks");
                for (var mark : commonMarks) inherited.add(mark.deepCopy());
            }
            next.add(node);
        }
        String suffix = last.path("text").asText().substring(range.endOffset());
        if (!suffix.isEmpty()) next.add(last.deepCopy().put("text", suffix));
        for (int i = range.endChildIndex() + 1; i < children.size(); i++) next.add(children.get(i));
        children.removeAll();
        ObjectNode previous = null;
        for (JsonNode node : next) {
            if (node instanceof ObjectNode text && "text".equals(text.path("type").asText())) {
                if (previous != null && sameMarks(previous, text)) {
                    previous.put("text", previous.path("text").asText() + text.path("text").asText());
                } else {
                    previous = text;
                    children.add(text);
                }
            } else {
                previous = null;
                children.add(node);
            }
        }
        return document(original, tree);
    }

    private List<JsonNode> marks(JsonNode node) {
        List<JsonNode> result = new ArrayList<>();
        for (var mark : node.path("marks")) result.add(mark);
        return result;
    }

    private boolean sameMarks(JsonNode left, JsonNode right) {
        var first = marks(left);
        var second = marks(right);
        return first.size() == second.size() && first.containsAll(second);
    }

    /**
     * 在精确正文快照的单个文本节点内替换已核对的原文，并重新校验整份正文。
     *
     * @param original 已保存的精确工作稿；调用方仍须核对正文 ID、Hash 和版本
     * @param path 从 doc 起逐层进入 content 数组的下标，不接受跨节点选区
     * @param startOffset 文本节点内 UTF-16 起点，包含
     * @param endOffset 文本节点内 UTF-16 终点，不包含
     * @param selectedText 用户实际选中的原文
     * @param replacement 待审阅的替换文字，空串表示删除选区
     * @return 保留其余节点和媒体证据的新正文值，不修改原快照
     */
    public ContentDocumentDTO replace(ContentDocumentDTO original, List<Integer> path, int startOffset,
            int endOffset, String selectedText, String replacement) {
        return replaceNode(original, path, startOffset, endOffset, selectedText, replacement, false);
    }

    private ContentDocumentDTO replaceNode(ContentDocumentDTO original, List<Integer> path, int startOffset,
            int endOffset, String selectedText, String replacement, boolean insertion) {
        if (original == null || original.contentType() != CreationContentTypeEnum.ARTICLE
                || !List.of(ContentDocumentService.RICH_SCHEMA_VERSION, ContentDocumentService.MEDIA_SCHEMA_VERSION)
                    .contains(original.schemaVersion())
                || path == null || path.isEmpty() || path.size() > MAX_PATH_DEPTH
                || selectedText == null || !insertion && selectedText.isEmpty() || replacement == null
                || replacement.length() > MAX_REPLACEMENT_CHARS) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        documents.validate(original, false);
        JsonNode tree = original.richText();
        JsonNode current = tree;
        ArrayNode parent = null;
        int childIndex = -1;
        for (Integer index : path) {
            if (index == null || index < 0 || !(current.get("content") instanceof ArrayNode content)
                    || index >= content.size()) {
                throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            }
            parent = content;
            childIndex = index;
            current = content.get(index);
        }
        if (!(current instanceof ObjectNode textNode) || !Objects.equals(textNode.path("type").asText(), "text")
                || !textNode.path("text").isTextual()) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        String text = textNode.get("text").textValue();
        if (startOffset < 0 || (insertion ? endOffset < startOffset : endOffset <= startOffset) || endOffset > text.length()
                || splitsSurrogate(text, startOffset) || splitsSurrogate(text, endOffset)) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        if (!text.substring(startOffset, endOffset).equals(selectedText)) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        String nextText = text.substring(0, startOffset) + replacement + text.substring(endOffset);
        if (nextText.isEmpty()) parent.remove(childIndex);
        else textNode.put("text", nextText);
        return document(original, tree);
    }

    private ContentDocumentDTO document(ContentDocumentDTO original, JsonNode tree) {
        return documents.validate(new ContentDocumentDTO(original.schemaVersion(), original.contentType(),
                original.presentationSubtype(), original.title(), original.summary(), original.markdown(),
                original.media(), tree, original.mediaAssets(), original.contentPlan()), false);
    }

    private boolean splitsSurrogate(String text, int offset) {
        return offset > 0 && offset < text.length() && Character.isHighSurrogate(text.charAt(offset - 1))
                && Character.isLowSurrogate(text.charAt(offset));
    }
}
