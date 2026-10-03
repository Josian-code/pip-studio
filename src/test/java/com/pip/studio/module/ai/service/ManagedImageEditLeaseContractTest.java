package com.pip.studio.module.ai.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ManagedImageStepInputDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 真实invoke的类型入口；以策略拒绝停止，不发送模型请求或创建计量记录。 */
class ManagedImageEditLeaseContractTest {
    private final ManagedImageStepInputDTO input = new ManagedImageStepInputDTO(
            1, 7L, "a".repeat(64), "hello", "1024x1024");

    @Test
    void imageEditIsBudgetProtectedButNotAnEntireWorkGenerationJob() {
        String edit = BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue();
        assertThat(BudgetedGenerationTypeEnum.isJob(edit)).isTrue();
        assertThat(BudgetedGenerationTypeEnum.isCommand("content.image.edit.generate")).isTrue();
        assertThat(BudgetedGenerationTypeEnum.commandForJob(edit)).isEqualTo("content.image.edit.generate");
        assertThat(ContentJobTypeEnum.isGeneration(edit)).isFalse();
        assertThat(ContentJobTypeEnum.supportsImageStep(edit, ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY)).isTrue();
        assertThat(ContentJobTypeEnum.supportsImageStep(edit, "image_edit:1")).isFalse();
        assertThat(ContentJobTypeEnum.supportsImageStep(edit, "image:0")).isFalse();
        assertThat(ContentJobTypeEnum.isImageStepJob("content.article.edit")).isFalse();
    }

    @Test
    void originalGenerationAndExactSingleEditReachTheSameControlledPolicyBoundary() {
        for (String type : new String[]{ContentJobTypeEnum.IMAGE_GENERATE.getValue(),
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue()}) {
            var quote = mock(ManagedImageStepQuoteService.class);
            var rejection = new BusinessException(Code.MODEL_PRICE_UNAVAILABLE);
            when(quote.executablePolicy(any(), eq(input))).thenThrow(rejection);
            var invocation = new ManagedImageModelInvocationService(quote, null, null, null, null, null);
            String key = ContentJobTypeEnum.IMAGE_GENERATE.getValue().equals(type) ? "image:0"
                    : ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY;

            assertThatThrownBy(() -> invocation.invoke(lease(type), 1L, "a".repeat(64), key, input, "b".repeat(64)))
                    .isSameAs(rejection);
            verify(quote).executablePolicy(any(), eq(input));
        }
    }

    @Test
    void wrongEditStepAndUnrelatedJobsCannotReadPolicyOrStartTheModel() {
        var quote = mock(ManagedImageStepQuoteService.class);
        var invocation = new ManagedImageModelInvocationService(quote, null, null, null, null, null);

        assertThatThrownBy(() -> invocation.invoke(lease(BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue()),
                1L, "a".repeat(64), "image_edit:1", input, "b".repeat(64))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> invocation.invoke(lease(BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue()),
                1L, "a".repeat(64), ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY, input, "b".repeat(64)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(quote);
    }

    private JobExecutionLeaseDTO lease(String type) {
        return new JobExecutionLeaseDTO(83L, 11L, 81L, 12L, null, type, "worker", "token", "trace");
    }
}
