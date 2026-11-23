package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 原检测 Prompt、分块流水线和报告映射，模型边界使用固定响应，不读旧文章或真实供应商。 */
class ContentQualityServiceWorkspaceTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final ContentQualityService service = new ContentQualityService(null, null, null, null, null,
            new ArticleQualityService(new ArticleRewriteCasebookService()), new ArticleRewriteCasebookService(),
            null, null, null, null);
    private static final String HTML = "<p>我们记录了三次试验，第二次的结果与第一次不同，需要继续核对具体条件。</p>";

    @Test void fastUsesActualScoreAndBlockEvidenceFromTheOriginalOneCallWorkflow() {
        var roles = new ArrayList<String>();
        var result = service.workspaceQuality("试验记录", HTML, "fast", (role, system, user, temperature, tokens, timeout) -> {
            roles.add(role);
            assertThat(user).contains("ai_taste_fast_detection_and_rewrite_brief", "full_text_reference", "三次试验");
            return fastReport();
        });
        var view = service.workspaceQualityView(result);
        assertThat(roles).containsExactly("executor");
        assertThat(view.path("llmDetection").path("overallAiRisk").asInt()).isEqualTo(63);
        assertThat(view.path("llmDetection").path("mode").asText()).isEqualTo("fast");
        assertThat(view.path("paragraphs")).isNotEmpty();
        assertThat(view.toString()).contains("过齐的解释节奏", "保留三次试验");
    }

    @Test void deepRunsOriginalPlanningOverviewBlockDiagnosisAndFinalCalibration() throws Exception {
        var tasks = new ArrayList<String>();
        var result = service.workspaceQuality("试验记录", HTML, "deep", (role, system, user, temperature, tokens, timeout) -> {
            assertThat(role).isEqualTo("strategy");
            try {
                var prompt = mapper.readTree(user);
                String task = prompt.path("task").asText();
                tasks.add(task);
                if (task.contains("planning")) return "{\"blocks\":[" + block() + "]}";
                if (task.equals("long_form_ai_taste_overview")) return "{\"overview_summary\":\"解释节奏过齐\",\"global_rewrite_guide\":[\"保留三次试验\"]}";
                if (task.equals("long_form_ai_taste_final_calibration")) return fastReport();
                return block();
            } catch (Exception error) { throw new IllegalStateException(error); }
        });
        assertThat(tasks).hasSize(4);
        assertThat(tasks.getFirst()).contains("planning");
        assertThat(tasks.get(1)).isEqualTo("long_form_ai_taste_overview");
        assertThat(tasks.get(2)).contains("block");
        assertThat(tasks.get(3)).isEqualTo("long_form_ai_taste_final_calibration");
        var view = service.workspaceQualityView(result);
        assertThat(view.path("llmDetection").path("overallAiRisk").asInt()).isEqualTo(63);
        assertThat(view.path("llmDetection").path("diagnosisPipeline").path("modelCallCount").asInt()).isEqualTo(4);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "negative", "tooLarge", "string", "riskMissing", "reasonMissing"})
    void incompleteModelReportsCannotTurnIntoAnInventedLowScore(String mutation) throws Exception {
        var report = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(fastReport());
        switch (mutation) {
            case "missing" -> report.remove("overall_ai_risk");
            case "negative" -> report.put("overall_ai_risk", -1);
            case "tooLarge" -> report.put("overall_ai_risk", 101);
            case "string" -> report.put("overall_ai_risk", "unknown");
            case "riskMissing" -> ((com.fasterxml.jackson.databind.node.ObjectNode) report.path("blocks").get(0)).remove("risk_level");
            case "reasonMissing" -> ((com.fasterxml.jackson.databind.node.ObjectNode) report.path("blocks").get(0)).remove("why_ai_like");
        }
        assertThatThrownBy(() -> service.workspaceQuality("标题", HTML, "fast", (a, b, c, d, e, f) -> report.toString()))
                .isInstanceOf(BusinessException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"light", "standard", "deep"})
    void originalBlockRewriteCarriesTierAndDeepTierRunsPrescriptionAcceptance(String tier) {
        var quality = service.workspaceQuality("原题", HTML, "fast", (a, b, c, d, e, f) -> fastReport());
        String source = "<p style=\"letter-spacing:1px\"><strong><span data-pip-text-node=\"0\">原段落文字足够完整，保留三次试验和事实条件，不应凭空添加数字。</span></strong></p>";
        var roles = new ArrayList<String>();
        var result = service.workspaceRewrite("原题", source, tier, quality, (role, system, user, temperature, tokens, timeout) -> {
            roles.add(role);
            if (role.equals("strategy")) {
                assertThat(system).contains("验收");
                return "{\"pass\":true,\"needs_repair\":false,\"risk_level_after\":\"low\",\"style_drift\":\"none\",\"unresolved\":[],\"new_issues\":[]}";
            }
            String label = switch (tier) { case "light" -> "轻度"; case "deep" -> "深度"; default -> "标准"; };
            assertThat(system).contains("局部返工", "data-pip-text-node");
            assertThat(user).contains("修订强度：" + label, "原段落文字", "待返工文本节点");
            return "{\"items\":[{\"id\":\"current\",\"text\":\"三次试验与事实条件都要保留，文字可以重新组织，却不能凭空添加任何数字。\"}]}";
        });
        assertThat(result).contains("data-pip-text-node=\"0\"", "<strong>", "letter-spacing:1px", "三次试验与事实条件都要保留");
        assertThat(roles.getFirst()).isEqualTo("executor");
        if (tier.equals("deep")) assertThat(roles).contains("strategy");
        else assertThat(roles).containsExactly("executor");
    }

    @Test void originalDeepRepairRepeatsOnlyWithinItsExistingTwoRoundLimit() {
        var quality = service.workspaceQuality("原题", HTML, "fast", (a, b, c, d, e, f) -> fastReport());
        String source = "<p><span data-pip-text-node=\"0\">原段落文字足够完整，保留三次试验和事实条件，不应凭空添加数字。</span></p>";
        var roles = new ArrayList<String>();
        service.workspaceRewrite("原题", source, "deep", quality, (role, system, user, temperature, tokens, timeout) -> {
            roles.add(role);
            if (role.equals("strategy")) return "{\"pass\":false,\"needs_repair\":true,\"risk_level_after\":\"medium\",\"style_drift\":\"none\","
                    + "\"unresolved\":[{\"block_id\":\"planned_block_001\",\"issue\":\"解释仍机械\",\"evidence_after\":\"三次试验与事实条件都要保留\",\"repair_instruction\":\"调整解释方式\"}],\"new_issues\":[]}";
            return "{\"items\":[{\"id\":\"current\",\"text\":\"三次试验与事实条件都要保留，文字可以重新组织，却不能凭空添加任何数字。\"}]}";
        });
        assertThat(roles).containsExactly("executor", "strategy", "executor", "strategy", "executor", "strategy");
    }

    @Test void workspaceDoesNotTurnUnknownBlockOrAcceptanceCallsIntoSuccessfulRewrite() {
        var quality = service.workspaceQuality("原题", HTML, "fast", (a, b, c, d, e, f) -> fastReport());
        String source = "<p><span data-pip-text-node=\"0\">原段落文字足够完整，不应凭空添加数字。</span></p>";
        assertThatThrownBy(() -> service.workspaceRewrite("原题", source, "deep", quality, (role, system, user, temperature, tokens, timeout) -> {
            if (role.equals("strategy")) throw new BusinessException(com.pip.studio.common.code.Code.MODEL_SELECTION_INVALID);
            return "{\"items\":[{\"id\":\"current\",\"text\":\"不能凭空添加数字，我们可以调整叙述的先后顺序。\"}]}";
        })).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.workspaceRewrite("原题", source, "standard", quality, (a, b, c, d, e, f) -> "{}"))
                .isInstanceOf(BusinessException.class);
    }

    static String block() {
        return """
                {"block_id":"planned_block_001","source_unit_indexes":[1],"heading":"","role":"section",
                "rewrite_granularity":"single_unit","estimated_chars":40,"planning_reason":"一个完整事实段落",
                "diagnosis_focus":"解释节奏","risk_level":"high","risk_labels":["过齐的解释节奏"],
                "why_ai_like":"句长和解释链过于整齐","rewrite_priority":4,"rewrite_goal":"保留三次试验，调整叙述节奏",
                "rewrite_actions":[{"issue":"解释节奏","action":"调整重复的连接方式","acceptance":"保留三次试验"}]}
                """;
    }

    static String fastReport() {
        return "{\"overall_ai_risk\":63,\"risk_summary\":\"解释节奏过齐\",\"distribution\":{\"human\":20,\"suspect\":30,\"ai\":50},"
                + "\"global_rewrite_guide\":[\"保留三次试验\"],\"do_not\":[\"不能虚构数字\"],\"blocks\":[" + block() + "]}";
    }
}
