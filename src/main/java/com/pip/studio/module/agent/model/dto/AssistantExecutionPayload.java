package com.pip.studio.module.agent.model.dto;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentEditSelectionDTO;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 经过结构检查的发送快照，引用、设备、会话权限在业务服务中复核。 */
public record AssistantExecutionPayload(String message, AssistantTarget initialTarget,
        Long sessionId, String requestId, AssistantTarget target, List<AssistantReference> contextRefs,
        boolean confirmed, String shortcut, ContentEditSelectionDTO selection, boolean rememberTarget,
        Long editCommandId, String editScopeHash, String confirmedQuote, Long sessionVersion) {
    /** 限制单条提问字符数。 */
    public static final int MAX_MESSAGE = 8000;
    /** 本轮全部摘录合计字符数。 */
    private static final int MAX_REFS = 24000;
    /** 受支持的文本快照类别。 */
    private static final Set<String> KINDS = Set.of("idea", "work", "material", "excerpt", "answer", "candidate");
    /** 只允许服务端定义的只读快捷入口。 */
    private static final Set<String> SHORTCUTS = Set.of("ideas", "trending", "drafts", "morning", "pending");

    public AssistantExecutionPayload {
        message = message == null ? "" : message.strip();
        requestId = key(requestId);
        target = target == null ? AssistantTarget.PLATFORM : target;
        if (message.isEmpty() || message.length() > MAX_MESSAGE || message.indexOf(0) >= 0
                || sessionId != null && sessionId <= 0 || shortcut != null && !SHORTCUTS.contains(shortcut)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "请检查对话、提问长度和快捷操作");
        }
        if (sessionVersion != null && sessionVersion < 0 || confirmedQuote != null &&
                (target.local() || selection != null || shortcut != null || !confirmedQuote.matches("[a-f0-9]{64}"))) {
            throw new BusinessException(Code.ASSISTANT_SCOPE_CHANGED);
        }
        if (initialTarget != null && (sessionId != null || rememberTarget && shortcut == null))
            throw new BusinessException(Code.ASSISTANT_SCOPE_CHANGED);
        contextRefs = contextRefs == null ? List.of() : contextRefs;
        int length = 0;
        if (contextRefs.size() > 8) throw new BusinessException(Code.PARAM_VERIFY_FAILED, "每轮最多引用 8 份资料");
        for (var ref : contextRefs) {
            if (ref == null || ref.kind() == null || !KINDS.contains(ref.kind())
                    || !valid(ref.label(), 180) || !valid(ref.id(), 128) || !valid(ref.text(), MAX_REFS)
                    || (length += ref.text().length()) > MAX_REFS) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED, "引用已失效或超过 24000 字，请重新选择");
            }
        }
        contextRefs = List.copyOf(contextRefs);
        if (target.local() && shortcut == null && !confirmed) throw new BusinessException(Code.ASSISTANT_SCOPE_CHANGED);
        boolean previous = contextRefs.size() == 1 && "candidate".equals(contextRefs.getFirst().kind());
        if (previous && !contextRefs.getFirst().id().matches("[1-9][0-9]{0,18}")
                || selection == null && contextRefs.stream().anyMatch(ref -> "candidate".equals(ref.kind()))
                || shortcut != null && !contextRefs.isEmpty()
                || selection != null && (!contextRefs.isEmpty() && !previous || shortcut != null || !confirmed
                   || !valid(selection.selectedText(), MAX_REFS) || message.length() > 1000)
                || (selection == null || target.local()) && (editCommandId != null || editScopeHash != null)
                || selection != null && !target.local() && (editCommandId == null || editCommandId <= 0
                   || editScopeHash == null || !editScopeHash.matches("[0-9a-f]{64}"))) {
            throw new BusinessException(Code.ASSISTANT_SCOPE_CHANGED);
        }
    }

    /** 选区只能带一份同选区候选，服务端通过原候选反查并核对内容。 */
    public Long previousCandidateId() {
        if (selection == null || contextRefs.isEmpty()) return null;
        try {
            return Long.valueOf(contextRefs.getFirst().id());
        } catch (NumberFormatException ex) {
            throw new BusinessException(Code.ASSISTANT_SCOPE_CHANGED);
        }
    }

    /** 旧客户端缺失请求键时由服务端生成，禁止空串和跨用途复用。 */
    public static String key(String raw) {
        if (raw == null) return UUID.randomUUID().toString();
        if (!raw.matches("[a-zA-Z0-9_-]{8,80}")) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return raw;
    }

    private static boolean valid(String raw, int limit) {
        return raw != null && !raw.isBlank() && raw.length() <= limit && raw.indexOf(0) < 0;
    }
}
