package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.ReplicaMethodModeEnum;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.content.model.dto.CreativeReplicaAnalysisPreparationDTO;
import com.pip.studio.module.content.model.dto.CreativeReplicaMethodDTO;
import com.pip.studio.module.content.model.vo.CreativeReplicaAnalysisVO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** 冻结历史方法 JSON 与新分析 HTTP 投影的离线边界。 */
class CreativeReplicaAnalysisContractTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void historicalUserAndSkipMethodsDoNotAcquireNewNullableField() throws Exception {
        for (var mode : new ReplicaMethodModeEnum[]{ReplicaMethodModeEnum.USER, ReplicaMethodModeEnum.SKIP}) {
            var old = new CreativeReplicaMethodDTO(mode,
                    mode == ReplicaMethodModeEnum.USER ? "原创结构" : null, 91L, "a".repeat(64), "b".repeat(64));
            var json = mapper.writeValueAsString(old);
            assertThat(json).doesNotContain("analysisCandidateId");
            assertThat(mapper.readValue(json, CreativeReplicaMethodDTO.class)).isEqualTo(old);
            assertThat(mapper.writeValueAsString(mapper.readValue(json, CreativeReplicaMethodDTO.class))).isEqualTo(json);
        }
        var adopted = new CreativeReplicaMethodDTO(ReplicaMethodModeEnum.AI, "审阅后方法",
                91L, "a".repeat(64), "b".repeat(64), 93L);
        assertThat(mapper.readValue(mapper.writeValueAsString(adopted), CreativeReplicaMethodDTO.class))
                .isEqualTo(adopted);
    }

    @Test
    void analysisResponseDoesNotExposeFrozenInputOrRawCommand() throws Exception {
        var policy = new CreationBudgetPolicyDTO(1, 51L, BigDecimal.TEN, "c".repeat(64));
        var command = new CommandRefDTO(81L, 11L, 12L, 77L,
                "content.replica.analysis.generate", "test", "analysis-123",
                "awaitingConfirmation", true, "high", null,
                "{\"secret\":\"raw-command\"}", null, "{\"secret\":\"raw-policy\"}",
                null, null, null, null, "private-trace", null, null, null);
        var dto = new CreativeReplicaAnalysisPreparationDTO(command, 71L, "d".repeat(64),
                42L, 3L, 91L, "a".repeat(64), policy, null, null, null, null);
        var json = mapper.writeValueAsString(CreativeReplicaAnalysisVO.from(dto));

        assertThat(json).contains("\"commandId\":\"81\"", "\"briefId\":\"42\"", "\"maximumQuotaUnits\":\"10.0000\"");
        assertThat(json).doesNotContain("raw-command", "raw-policy", "private-trace", "walletId",
                "inputHash", "inputId", "operatorUserId");
    }
}
