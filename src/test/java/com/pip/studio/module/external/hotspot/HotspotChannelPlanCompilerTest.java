package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HotspotChannelPlanCompilerTest {

    private final HotspotChannelPlanCompiler compiler = new HotspotChannelPlanCompiler();

    @Test
    void compilesAndCachesJsonPathsAndSelectorsByChannelAndConfigHash() {
        HotspotFetchChannelDTO channel = new HotspotFetchChannelDTO(
                "example-hot",
                "Example",
                "json",
                "https://example.com",
                """
                        {
                          "apiUrl": "https://example.com/api/hot",
                          "itemsPath": "data.items",
                          "titlePath": "title|name",
                          "itemSelector": ".item",
                          "titleSelector": ".title"
                        }
                        """,
                "UTC"
        );

        HotspotChannelPlanCompiler.CompiledChannelPlan first = compiler.compile(channel);
        HotspotChannelPlanCompiler.CompiledChannelPlan second = compiler.compile(channel);

        assertThat(second).isSameAs(first);
        assertThat(first.sourceKey()).isEqualTo("example-hot");
        assertThat(first.jsonPaths()).hasSize(3);
        assertThat(first.selectors()).hasSize(2);
        assertThat(first.configHash()).hasSize(64);
    }

    @Test
    void rejectsRecursiveOrScriptJsonPath() {
        assertThatThrownBy(() -> compiler.validateAndNormalize("""
                {"itemsPath":"$..items"}
                """))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.REQUEST_BODY_INVALID.getCode());

        assertThatThrownBy(() -> compiler.validateAndNormalize("""
                {"itemsPath":"$[(@.length-1)]"}
                """))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.REQUEST_BODY_INVALID.getCode());
    }

    @Test
    void rejectsInvalidSelectorDuringCompilation() {
        assertThatThrownBy(() -> compiler.validateAndNormalize("""
                {"itemSelector":"div["}
                """))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Selector");
    }

    @Test
    void rejectsKnownPathWithNonStringValueThroughSchema() {
        assertThatThrownBy(() -> compiler.validateAndNormalize("""
                {"itemsPath":["data","items"]}
                """))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("热点渠道配置无效");
    }
}
