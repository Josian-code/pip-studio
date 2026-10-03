package com.pip.studio.module.account.service;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.mapper.TbPlatformIntegrationAssessmentMapper;
import com.pip.studio.module.account.mapper.TbPlatformIntegrationSubmissionMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleReviewMapper;
import com.pip.studio.module.account.mapper.TbPlatformValidationRunMapper;
import com.pip.studio.module.account.model.form.PlatformControlledAttemptOutcomeForm;
import com.pip.studio.module.account.model.form.PlatformControlledDraftReceiptForm;
import com.pip.studio.module.account.model.form.PlatformControlledSubmissionReceiptForm;
import com.pip.studio.module.account.model.form.PlatformDeliveryObservationForm;
import com.pip.studio.module.account.model.form.PlatformIntegrationAssessmentForm;
import com.pip.studio.module.account.model.form.PlatformIntegrationSubmissionForm;
import com.pip.studio.module.account.model.form.PlatformRuleReviewForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;

/** 用真实Bean Validation核对治理请求键；历史原键仅允许原身份只读回查，不重新编码。 */
@ExtendWith(MockitoExtension.class)
class PlatformGovernanceRequestIdTest {
    @Mock private AdminPermissionService permissions;
    @Mock private WorkspaceService workspaces;
    @Mock private TbPlatformIntegrationSubmissionMapper submissionRows;
    @Mock private TbPlatformIntegrationAssessmentMapper assessmentRows;
    @Mock private TbPlatformRuleReviewMapper reviewRows;
    @Mock private TbPlatformValidationRunMapper validationRows;
    @InjectMocks private PlatformIntegrationSubmissionService submissions;
    @InjectMocks private PlatformIntegrationAssessmentService assessments;
    @InjectMocks private PlatformControlledDraftReceiptService receipts;
    @InjectMocks private PlatformControlledAttemptOutcomeService outcomes;
    @InjectMocks private PlatformDeliveryObservationService observations;
    @InjectMocks private PlatformRuleReviewService reviews;

    @Test
    void standardLowercaseUuidIsAcceptedByAllObservationAndReviewForms() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            for (var form : forms("01234567-89ab-cdef-0123-456789abcdef")) {
                assertThat(validator.validateProperty(form, "requestId")).as(form.getClass().getSimpleName()).isEmpty();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"01234567-89ab-cdef-456789abcdef", "01234567-89AB-CDEF-0123-456789ABCDEF", "not-a-uuid"})
    void newFormsDoNotAcceptTruncatedUppercaseOrArbitraryKeys(String key) {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            for (var form : forms(key)) {
                assertThat(validator.validateProperty(form, "requestId")).as(form.getClass().getSimpleName()).isNotEmpty();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"01234567-89ab-cdef-0123-456789abcdef", "01234567-89ab-cdef-456789abcdef"})
    void readOnlyRecoveryCanLookUpExactStandardOrLegacyKeyWithoutCreatingFacts(String key) {
        var actor = new CurrentUserIdentity(2L, "reviewer", "user");
        // 缺失记录仍返回原Owner业务错误；关键是合法原键已进入有权精确查询，而非格式提前拒绝。
        assertThatThrownBy(() -> submissions.byRequest(actor, 1L, key)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> assessments.byRequest(actor, 1L, key)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> receipts.byRequest(actor, 1L, key)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> receipts.submissionByRequest(actor, 1L, key)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> outcomes.byRequest(actor, 1L, key)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> observations.byRequest(actor, 1L, key)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> reviews.byRequest(actor, 1L, key)).isInstanceOf(BusinessException.class);
        verify(submissionRows).selectOne(any());
        verify(assessmentRows).selectOne(any());
        verify(validationRows, times(4)).selectOne(any());
        verify(reviewRows).selectOne(any());
    }

    @Test
    void invalidRecoveryKeyCannotReachStorage() {
        var actor = new CurrentUserIdentity(2L, "reviewer", "user");
        assertThatThrownBy(() -> submissions.byRequest(actor, 1L, "not-a-uuid")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> assessments.byRequest(actor, 1L, "not-a-uuid")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> receipts.byRequest(actor, 1L, "not-a-uuid")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> receipts.submissionByRequest(actor, 1L, "not-a-uuid")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> outcomes.byRequest(actor, 1L, "not-a-uuid")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> observations.byRequest(actor, 1L, "not-a-uuid")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> reviews.byRequest(actor, 1L, "not-a-uuid")).isInstanceOf(BusinessException.class);
        verifyNoInteractions(submissionRows, assessmentRows, validationRows, reviewRows);
    }

    private List<Object> forms(String key) {
        String hash = "a".repeat(64);
        return List.of(
                new PlatformRuleReviewForm(key, 1L, "test_scene", 1L, 0L, 0L, hash, "needsEvidence", null, null, List.of(), null, "隔离资产"),
                new PlatformControlledDraftReceiptForm(key, 1L, 1L, 1L, "test_scene", 1L, 0L, 0L, hash, "隔离资产"),
                new PlatformControlledSubmissionReceiptForm(key, 1L, 1L, 1L, "test_scene", 1L, 0L, 0L, hash, "隔离资产"),
                new PlatformControlledAttemptOutcomeForm(key, 1L, 1L, "test_scene", 1L, 0L, 0L, hash),
                new PlatformDeliveryObservationForm(key, 1L, 1L, "test_scene", 1L, 0L, 0L, hash),
                new PlatformIntegrationAssessmentForm(key, 1L, 1L, 0L, 0L, hash, "accountIdentity", "corroborated", "隔离资产"),
                new PlatformIntegrationSubmissionForm(key, 1L, "test_scene", 1L, 0L, 0L, hash, 1L, "accountInspection",
                        "draftVisible", hash, "1", hash, "serverWorker", LocalDateTime.now(), "隔离资产"));
    }
}
