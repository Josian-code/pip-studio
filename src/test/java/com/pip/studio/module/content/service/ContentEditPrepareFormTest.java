package com.pip.studio.module.content.service;

import com.pip.studio.module.content.model.dto.ContentEditTextRangeDTO;
import com.pip.studio.module.content.model.form.ContentEditPrepareForm;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 使用真实 Bean Validation，互斥版本不能因零偏移或缺省字段绕过。 */
class ContentEditPrepareFormTest {
    private static final ValidatorFactory VALIDATION = Validation.buildDefaultValidatorFactory();
    private final ContentEditTextRangeDTO range = new ContentEditTextRangeDTO(List.of(0), 0, 1, 1, 2);

    @AfterAll
    static void closeValidation() {
        VALIDATION.close();
    }

    @Test void acceptsCursorInsertionOnlyWhenTheOperationIsExplicit() {
        var insert = new ContentEditPrepareForm(11L, 42L, 43L, 7L, 2L, "a".repeat(64), List.of(0, 0),
                0, 0, "", "续写", "edit-12345", null, null, "insertAfter");
        var empty = new ContentEditPrepareForm(11L, 42L, 43L, 7L, 2L, "a".repeat(64), null,
                null, null, "", "续写", "edit-12345", 2,
                new ContentEditTextRangeDTO(List.of(0), 0, 0, 0, 0), "insertAfter");
        var replace = new ContentEditPrepareForm(11L, 42L, 43L, 7L, 2L, "a".repeat(64), List.of(0, 0),
                0, 0, "", "替换", "edit-12345", null, null, "replace");
        assertThat(VALIDATION.getValidator().validate(insert)).isEmpty();
        assertThat(VALIDATION.getValidator().validate(empty)).isEmpty();
        assertThat(VALIDATION.getValidator().validate(replace)).isNotEmpty();
    }

    @Test
    void acceptsOriginalSingleNodeAndExplicitVersionOneWithoutChangingIdentity() {
        var original = form(null, List.of(0, 0), 0, 2, null);
        var explicit = form(1, List.of(0, 0), 0, 2, null);

        assertThat(VALIDATION.getValidator().validate(original)).isEmpty();
        assertThat(VALIDATION.getValidator().validate(explicit)).isEmpty();
        assertThat(explicit.selection()).isEqualTo(original.selection());
        assertThat(explicit.selection().selectionVersion()).isNull();
    }

    @Test
    void acceptsOnlyTheRangeShapeForVersionTwo() {
        var value = form(2, null, null, null, range);

        assertThat(VALIDATION.getValidator().validate(value)).isEmpty();
        assertThat(value.selection().range()).isEqualTo(range);
        assertThat(value.selection().path()).isNull();
    }

    @Test
    void rejectsZeroLegacyOffsetMixedWithRangeAndMissingOrUnknownVersions() {
        for (var invalid : List.of(
                form(2, null, 0, null, range),
                form(2, List.of(0), null, null, range),
                form(2, null, null, 2, range),
                form(2, null, null, null, null),
                form(1, List.of(0), 0, 2, range),
                form(null, null, null, null, range),
                form(null, List.of(), 0, 2, null),
                form(3, null, null, null, range))) {
            assertThat(VALIDATION.getValidator().validate(invalid)).isNotEmpty();
        }
    }

    @Test
    void validatesTheNestedRangeAndItsPath() {
        for (var invalid : List.of(
                new ContentEditTextRangeDTO(List.of(), 0, 0, 1, 1),
                new ContentEditTextRangeDTO(List.of(-1), 0, 0, 1, 1),
                new ContentEditTextRangeDTO(List.of(0), null, 0, 1, 1),
                new ContentEditTextRangeDTO(List.of(0), 0, -1, 1, 1))) {
            assertThat(VALIDATION.getValidator().validate(form(2, null, null, null, invalid))).isNotEmpty();
        }
    }

    private ContentEditPrepareForm form(Integer version, List<Integer> path, Integer from,
            Integer to, ContentEditTextRangeDTO value) {
        return new ContentEditPrepareForm(11L, 42L, 43L, 7L, 2L, "a".repeat(64), path,
                from, to, "原文", "更简洁", "edit-12345", version, value);
    }
}
