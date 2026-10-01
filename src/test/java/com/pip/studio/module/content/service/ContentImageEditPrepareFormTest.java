package com.pip.studio.module.content.service;

import com.pip.studio.common.enums.ContentImageEditOperationEnum;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.module.content.model.dto.ContentImageEditTargetDTO;
import com.pip.studio.module.content.model.form.ContentImageEditPrepareForm;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 用户不经显式选择不能启参考图报价，新增位置及混合定位在收费前被拒。 */
class ContentImageEditPrepareFormTest {
    @Test
    void requiresExplicitReferenceAndARealReplacePosition() {
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var append = new ContentImageEditTargetDTO(ContentImageEditOperationEnum.APPEND_GALLERY,
                    ContentMediaRoleEnum.GALLERY, null, null, null, null);
            var replace = new ContentImageEditTargetDTO(ContentImageEditOperationEnum.REPLACE_GALLERY,
                    ContentMediaRoleEnum.GALLERY, 0, null, null, 1L);
            var freshCover = new ContentImageEditTargetDTO(ContentImageEditOperationEnum.SET_COVER,
                    ContentMediaRoleEnum.COVER, null, null, null, null);

            assertThat(validation.getValidator().validate(form(append, false))).isEmpty();
            assertThat(validation.getValidator().validate(form(replace, true))).isEmpty();
            assertThat(validation.getValidator().validate(form(append, true))).isNotEmpty();
            assertThat(validation.getValidator().validate(form(freshCover, true))).isNotEmpty();
            assertThat(validation.getValidator().validate(form(replace, null))).isNotEmpty();
            var mixed = new ContentImageEditTargetDTO(ContentImageEditOperationEnum.REPLACE_GALLERY,
                    ContentMediaRoleEnum.GALLERY, 0, null, -1, 1L);
            assertThat(validation.getValidator().validate(form(mixed, false))).isNotEmpty();
        }
    }

    private ContentImageEditPrepareForm form(ContentImageEditTargetDTO target, Boolean reference) {
        return new ContentImageEditPrepareForm(11L, 42L, 43L, 7L, 2L, "a".repeat(64),
                target, "hello", 1024, 1024, reference, "aabbccdd-1122-3344-5566-aabbccddeeff");
    }
}
