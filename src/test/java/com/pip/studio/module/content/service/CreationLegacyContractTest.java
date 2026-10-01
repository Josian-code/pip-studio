package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.JobService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * 源码推导的离线协议夹具，不代表真实模型生成或平台投递验收。
 */
@ExtendWith(MockitoExtension.class)
class CreationLegacyContractTest {
    private final ObjectMapper json = new ObjectMapper();
    @Mock private JobService jobApplicationService;
    @InjectMocks private ContentGenerationService generationService;

    @Test
    void existingHttpActionsAndMultipartDispatchRemainAvailable() throws Exception {
        JsonNode fixtures = json.readTree(resource("legacy-http-contracts.json"));
        for (JsonNode contract : fixtures.path("contracts")) {
            Class<?> controller = Class.forName("com.pip.studio.module." + contract.path("controller").asText());
            var method = Arrays.stream(controller.getDeclaredMethods())
                    .filter(candidate -> candidate.getName().equals(contract.path("method").asText()))
                    .findFirst().orElseThrow();
            String prefix = controller.getAnnotation(RequestMapping.class).value()[0];
            String path;
            if ("POST".equals(contract.path("verb").asText())) {
                PostMapping mapping = method.getAnnotation(PostMapping.class);
                assertThat(mapping).as(method.toString()).isNotNull();
                path = mapping.value()[0];
                if (contract.has("consumes")) {
                    assertThat(mapping.consumes()).containsExactly(contract.path("consumes").asText());
                }
                if (contract.has("produces")) {
                    assertThat(mapping.produces()).containsExactly(contract.path("produces").asText());
                }
            } else {
                path = method.getAnnotation(GetMapping.class).value()[0];
            }
            assertThat(prefix + path).isEqualTo(contract.path("path").asText());
        }
    }

    @Test
    void completedStreamMatchesGoldenEventsAndEndsWithoutAnotherRead() throws Exception {
        when(jobApplicationService.findJobRef(701L)).thenReturn(job("completed",
                "{\"partial_content\":\"hello\",\"contentItemId\":501,\"content_format\":\"markdown\",\"stage\":\"save_draft\"}"));
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        generationService.writeGenerationEvents(701L, output);

        var actual = output.toString(StandardCharsets.UTF_8).lines().toList();
        var expected = resource("article-complete.ndjson").lines().toList();
        assertThat(actual).hasSameSizeAs(expected);
        for (int i = 0; i < actual.size(); i++) {
            assertThat(json.readTree(actual.get(i))).isEqualTo(json.readTree(expected.get(i)));
        }
    }

    @Test
    void canceledStreamRetainsErrorTerminalProtocol() throws IOException {
        when(jobApplicationService.findJobRef(701L)).thenReturn(job("canceled", "{}"));
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        generationService.writeGenerationEvents(701L, output);

        assertThat(output.toString(StandardCharsets.UTF_8)).contains("\"type\":\"error\"", "\"status\":\"canceled\"");
    }

    @Test
    void replacementUsesWholeContentNotDelta() {
        PayloadObject output = new PayloadObject();
        output.put("content_format", "html");
        output.put("stage", "refine");

        PayloadObject event = ReflectionTestUtils.invokeMethod(generationService, "replaceEvent", 701L, output, "<p>new</p>");

        assertThat(event).isNotNull();
        assertThat(event.get("type").asText()).isEqualTo("replace");
        assertThat(event.get("content").asText()).isEqualTo("<p>new</p>");
        assertThat(event.has("delta")).isFalse();
    }

    private JobRefDTO job(String status, String output) {
        return new JobRefDTO(701L, 100L, 701L, null, "", "trace-fixture", 9L, 301L,
                null, "article_generate", status, "{}", output, "done", 1, 1, 300, false, null, null, null);
    }

    private String resource(String name) throws IOException {
        try (InputStream input = getClass().getResourceAsStream("/creation-fixtures/" + name)) {
            assertThat(input).isNotNull();
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
