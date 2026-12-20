package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WechatAuthorProjectionTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void explicitBlankAndOverridesSurviveAccountChanges() {
        var fields = mapper.createObjectNode();
        var frozen = PublishPackagePreparationService.withDefaultAuthor(fields, " 阿禾 ");
        assertEquals("阿禾", frozen.path("author").asText());
        assertFalse(fields.has("author"));
        assertEquals(frozen, PublishPackagePreparationService.withDefaultAuthor(frozen, "新署名"));
        fields.put("author", "");
        assertEquals("", PublishPackagePreparationService.withDefaultAuthor(fields, "新署名").get("author").asText());
    }
}
