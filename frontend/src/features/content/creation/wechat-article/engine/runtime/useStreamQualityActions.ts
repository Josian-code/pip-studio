import { useWriterWorkbenchHost } from "./writerWorkbenchHost";
import { nextTick } from "vue";

import { checkArticleQuality, createConfirmedAigcCommand, reduceArticleAi } from "@/features/content/aigc";
import { getArticleEditorPayload } from "@/features/content/editor";
import { delay } from "@/shared/lib/timing";

import { qualityPayloadHasScore, qualityPayloadUsesLlm } from "../../lib/qualityPayload";
import { reduceAiUpdateMessage } from "../../lib/reduceAiMessage";
import { errorMessage, isAbortError, refValue } from "./streamQualityHelpers";
import type {
  AiReduceDropdownEvent,
  CancelQualityOptions,
  EditorPayload,
  PollQualityOptions,
  QualityCheckResult,
  RefreshQualityOptions,
  StreamQualityActionsOptions,
} from "./streamQualityTypes";

export function useStreamQualityActions(options: StreamQualityActionsOptions = {} as StreamQualityActionsOptions) {
  const host = useWriterWorkbenchHost();
  const {
    stream,
    aiTasteMode,
    aiReduceTier,
    qualityChecking,
    postReduceQualityRefreshing,
    humanizingDraft,
    qualityOverlayEnabled,
    streamNeedsSync,
    streamHasScore,
    streamQualityModeMatches,
    streamQualityParagraphs,
    streamQualityStale,
    streamQualityUsesLlm,
    saveStreamDraft,
    shellSession,
    hydrateExistingDraft,
    applyQualityPayload,
    applyPreviewQualityMarks,
    notify,
  } = options;
  const saveStreamDraftSafe = (saveOptions?: { silent?: boolean; syncRoute?: boolean }) =>
    saveStreamDraft(saveOptions) ?? Promise.resolve(false);
  const applyQualityPayloadSafe = applyQualityPayload || (() => {});
  const hydrateExistingDraftSafe = hydrateExistingDraft || (() => {});
  const applyPreviewQualityMarksSafe = applyPreviewQualityMarks || (() => {});
  let qualityAbortController: AbortController | null = null;
  let reduceAbortController: AbortController | null = null;
  let qualityCancelRequested = false;
  let reduceCancelRequested = false;
  let postReduceCancelRequested = false;

  function abortQualityRequest() {
    qualityCancelRequested = true;
    postReduceCancelRequested = true;
    qualityAbortController?.abort();
  }

  function cancelStreamQualityScore(options: CancelQualityOptions = {}) {
    if (host) {
      void Promise.resolve(host.cancelReview?.()).catch((error) => notify.error(errorMessage(error) || "停止检测失败"));
      return;
    }
    const wasRunning = Boolean(refValue(qualityChecking) || refValue(postReduceQualityRefreshing));
    const messageKey = refValue(postReduceQualityRefreshing) ? "reduce-ai-postcheck" : "reduce-ai-detect";
    abortQualityRequest();
    qualityChecking.value = false;
    postReduceQualityRefreshing.value = false;
    if (wasRunning && !options.silent) {
      notify.success({
        content: "已停止 AI 味检测",
        key: messageKey,
        duration: 1.4,
      });
    }
  }

  function cancelAiReduction() {
    if (host) {
      void Promise.resolve(host.cancelReview?.()).catch((error) => notify.error(errorMessage(error) || "停止降 AIGC 失败"));
      return;
    }
    const wasRunning = Boolean(
      refValue(humanizingDraft) || refValue(qualityChecking) || refValue(postReduceQualityRefreshing)
    );
    const messageKey = refValue(postReduceQualityRefreshing) ? "reduce-ai-postcheck" : "reduce-ai-detect";
    reduceCancelRequested = true;
    reduceAbortController?.abort();
    abortQualityRequest();
    qualityChecking.value = false;
    postReduceQualityRefreshing.value = false;
    humanizingDraft.value = false;
    if (wasRunning) {
      notify.success({
        content: "已停止降 AIGC",
        key: messageKey,
        duration: 1.4,
      });
    }
  }

  async function ensureSavedArticleForQuality() {
    if (!stream.articleId || streamNeedsSync.value) {
      const ok = await saveStreamDraftSafe({ silent: true });
      if (!ok) return false;
    }
    if (!stream.articleId) {
      notify.error("草稿还没保存成功，暂时无法检测。");
      return false;
    }
    return true;
  }

  async function refreshStreamQualityScore(options: RefreshQualityOptions = {}) {
    if (host) {
      if (host.readOnly.value || host.saving.value || stream.active || qualityChecking.value
          || host.document.value.qualityChecking || host.document.value.humanizing) return false;
      qualityChecking.value = true;
      try {
        await host.checkQuality({ aiTasteMode: aiTasteMode.value === "fast" ? "fast" : "deep" });
        return Boolean(host.document.value.quality);
      } catch (error) {
        if (!options.silent) notify.error(errorMessage(error) || "AI 味评分刷新失败");
        return false;
      } finally { qualityChecking.value = false; }
    }
    if (!stream.markdown.trim()) {
      notify.warning("先准备好正文，再检测 AI 味评分。");
      return false;
    }
    if (stream.active) {
      notify.warning("正文还在生成中，等这一轮完成后再检测。");
      return false;
    }

    qualityCancelRequested = false;
    qualityChecking.value = true;
    const controller = new AbortController();
    qualityAbortController = controller;
    try {
      const ready = await ensureSavedArticleForQuality();
      if (!ready) return false;
      if (qualityCancelRequested || controller.signal.aborted) return "canceled";
      const requestPayload = {
        forceLlm: true,
        detector: options.detector || "llm",
        qualityProvider: "llm",
        aiTasteMode: aiTasteMode.value,
      };
      const articleId = stream.articleId;
      if (!articleId) return false;
      const commandId = await createConfirmedAigcCommand(
        shellSession,
        "content.quality_check",
        "aigc-quality-check",
        {
          articleId,
          ...requestPayload,
        },
        {
          commandEntry: "article.editor.qualityCheck",
          detector: requestPayload.detector,
        }
      );
      const result = await checkArticleQuality(
        articleId,
        { ...requestPayload, commandId },
        {
          signal: controller.signal,
        }
      );
      if (qualityCancelRequested || controller.signal.aborted) return "canceled";
      const checkedArticle = result.article || {};
      const quality = result.quality || checkedArticle.quality || {};
      applyQualityPayloadSafe(quality, checkedArticle);
      if (!options.silent) {
        notify.success(result.message || "AI 味评分已刷新。");
      }
      return true;
    } catch (error) {
      if (isAbortError(error) || qualityCancelRequested) {
        return "canceled";
      }
      if (!options.silent) {
        notify.error(errorMessage(error) || "AI 味评分刷新失败");
      }
      return false;
    } finally {
      if (qualityAbortController === controller) {
        qualityAbortController = null;
      }
      qualityChecking.value = false;
    }
  }

  async function toggleQualityOverlay() {
    if (qualityOverlayEnabled.value) {
      qualityOverlayEnabled.value = false;
      nextTick(() => applyPreviewQualityMarksSafe());
      return;
    }
    if (!streamQualityParagraphs.value.length || streamQualityStale.value) {
      const ok = await refreshStreamQualityScore({ silent: true });
      if (ok === "canceled") return;
      if (!ok || !streamQualityParagraphs.value.length) {
        notify.warning("还没有可标记的段落评分。");
        return;
      }
    }
    qualityOverlayEnabled.value = true;
    nextTick(() => applyPreviewQualityMarksSafe());
  }

  function handleAiReduceDropdown(event: AiReduceDropdownEvent) {
    const key = String(event?.key || "standard");
    aiReduceTier.value = ["light", "standard", "deep"].includes(key) ? key : "standard";
    void reduceAiFlavorForStreamDraft();
  }

  async function pollPostReduceQualityScore(options: PollQualityOptions = {}) {
    if (host) return false;
    const articleId = options.articleId || stream.articleId;
    if (!articleId) return false;
    const messageKey = options.messageKey || "reduce-ai-postcheck";
    postReduceCancelRequested = false;
    postReduceQualityRefreshing.value = true;
    try {
      for (let attempt = 0; attempt < 14; attempt += 1) {
        if (postReduceCancelRequested) return "canceled";
        await delay(attempt === 0 ? 1600 : 2600);
        if (postReduceCancelRequested) return "canceled";
        const data = (await getArticleEditorPayload(articleId)) as EditorPayload;
        const article = data.article || {};
        const quality = article.quality || {};
        if (qualityPayloadHasScore(quality) && (quality?.scoreSource === "tencent_zhuque" || qualityPayloadUsesLlm(quality))) {
          applyQualityPayloadSafe(quality, article);
          if (!options.silent) {
            notify.success({ content: "降低后的 AI 味评分已刷新。", key: messageKey, duration: 1.6 });
          }
          return true;
        }
      }
      if (!options.silent) {
        notify.warning({
          content: "正文已更新，AI 味评分还在刷新中，稍后可点一次 AI 味评分查看。",
          key: messageKey,
          duration: 3,
        });
      }
      return false;
    } catch (error) {
      if (!options.silent) {
        notify.warning({
          content: errorMessage(error) || "正文已更新，但 AI 味评分刷新状态暂时获取失败。",
          key: messageKey,
          duration: 3,
        });
      }
      return false;
    } finally {
      postReduceQualityRefreshing.value = false;
    }
  }

  async function reduceAiFlavorForStreamDraft() {
    if (host) {
      if (host.readOnly.value || host.saving.value || stream.active || humanizingDraft.value
          || host.document.value.qualityChecking || host.document.value.humanizing) return;
      humanizingDraft.value = true;
      try {
        await host.humanize({ aiTasteMode: "deep", reduceAiTier: aiReduceTier.value === "light"
          ? "light" : aiReduceTier.value === "deep" ? "deep" : "standard" });
      } catch (error) { notify.error(errorMessage(error) || "降 AIGC 失败"); }
      finally { humanizingDraft.value = false; }
      return;
    }
    if (!stream.markdown.trim()) {
      notify.warning("先准备好正文，再降低 AI 味道。");
      return;
    }
    if (stream.active) {
      notify.warning("正文还在生成中，等这一轮完成后再修订。");
      return;
    }

    humanizingDraft.value = true;
    reduceCancelRequested = false;
    try {
      if (!stream.articleId || streamNeedsSync.value) {
        const ok = await saveStreamDraftSafe({ silent: true });
        if (!ok) return;
      }
      if (!stream.articleId) {
        notify.error("草稿还没保存成功，暂时无法修订。");
        return;
      }
      if (reduceCancelRequested) return;
      if (
        streamQualityStale.value ||
        !streamQualityUsesLlm.value ||
        !streamHasScore.value ||
        !streamQualityModeMatches.value
      ) {
        notify.loading({ content: "先调用大模型检测，生成修改指导书。", key: "reduce-ai-detect", duration: 0 });
        const checked = await refreshStreamQualityScore({ silent: true, detector: "llm" });
        if (checked === "canceled" || reduceCancelRequested) {
          return;
        }
        if (!checked || !streamQualityUsesLlm.value) {
          notify.error({ content: "大模型检测没有生成可用指导书，暂时不能降低 AI 味道。", key: "reduce-ai-detect" });
          return;
        }
        notify.success({ content: "大模型检测完成，开始降低 AI 味道。", key: "reduce-ai-detect", duration: 1.2 });
      }
      if (reduceCancelRequested) return;
      const controller = new AbortController();
      reduceAbortController = controller;
      const rewritePayload = {
        strength: aiReduceTier.value === "deep" ? "strong" : aiReduceTier.value === "light" ? "light" : "standard",
        target: "wechat",
        source: "article_editor",
        aiTasteMode: "deep",
        reduceAiTier: aiReduceTier.value,
      };
      const commandId = await createConfirmedAigcCommand(
        shellSession,
        "content.reduce_ai",
        "aigc-reduce-ai",
        {
          articleId: stream.articleId,
          ...rewritePayload,
        },
        {
          commandEntry: "article.editor.reduceAi",
          reduceAiTier: aiReduceTier.value,
        }
      );
      const result = await reduceArticleAi(
        stream.articleId,
        {
          ...rewritePayload,
          commandId,
        },
        { signal: controller.signal }
      );
      if (reduceCancelRequested || controller.signal.aborted) return;
      hydrateExistingDraftSafe(result, { forceEditorRefresh: true });
      qualityOverlayEnabled.value = false;
      const responseQuality = result.quality || result.article?.quality || {};
      if (result.needsFinalQualityCheck || !qualityPayloadHasScore(responseQuality) || !streamHasScore.value) {
        notify.success({ content: reduceAiUpdateMessage(result), key: "reduce-ai-postcheck", duration: 2.4 });
        void pollPostReduceQualityScore({ articleId: stream.articleId, messageKey: "reduce-ai-postcheck" });
        return;
      }
      notify.success(result.message || "降低 AI 味道已完成。");
    } catch (error) {
      if (isAbortError(error) || reduceCancelRequested) {
        return;
      }
      notify.error(errorMessage(error) || "降低 AI 味道失败");
    } finally {
      reduceAbortController = null;
      humanizingDraft.value = false;
    }
  }

  return {
    cancelAiReduction,
    cancelStreamQualityScore,
    ensureSavedArticleForQuality,
    handleAiReduceDropdown,
    pollPostReduceQualityScore,
    reduceAiFlavorForStreamDraft,
    refreshStreamQualityScore,
    toggleQualityOverlay,
  };
}
