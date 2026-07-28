package com.pip.studio.module.external.ai.client;

import com.pip.studio.module.external.ai.model.dto.ModelCatalogItemDTO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ModelCatalogClientTest {

    private final ModelCatalogClient service = new ModelCatalogClient();

    @Test
    void parseModelsReadsOpenAiCompatibleDataWithoutJsonQuotes() {
        List<ModelCatalogItemDTO> models = service.parseModels("""
                {"data":[
                  {"id":"z-model","owned_by":"provider-z"},
                  {"id":"a-model","owned_by":"provider-a"}
                ]}
                """);

        assertThat(models)
                .extracting(ModelCatalogItemDTO::id)
                .containsExactly("a-model", "z-model");
        assertThat(models.get(0).ownedBy()).isEqualTo("provider-a");
    }
}
