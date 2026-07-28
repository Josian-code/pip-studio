package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.material.model.dto.ArticleContentPlanSnapshot;
import com.pip.studio.module.material.model.dto.InlineImageGenerationItem;
import com.pip.studio.module.material.model.dto.InlineImageGenerationResult;
import com.pip.studio.module.material.service.ArticleMediaService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArticleInlineImageJobServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private TbJobMapper jobMapper;

    @Mock
    private ArticleMediaService articleMediaService;

    @Mock
    private JobCenterService jobCenterService;

    @Mock
    private JobPlatformFactService jobPlatformFactService;

    @Test
    void executeClaimedJobWritesInlineImageOutputParentPatchAndJobFactPayload() throws Exception {
        TbJob task = new TbJob();
        task.setId(501L);
        task.setType("article_inline_images");
        task.setInputJson("""
                {
                  "article_id": 801,
                  "parent_task_id": 900,
                  "content_plan": {
                    "sections": [
                      {
                        "plan_section_id": "s1",
                        "plan_section_index": 1,
                        "heading": "开头",
                        "goal": "建立问题"
                      }
                    ],
                    "visual_plan": {
                      "enabled": true,
                      "image_slots": [
                        {
                          "image_id": "hero",
                          "prompt": "一张增长复盘配图",
                          "insert_after_section_index": 1,
                          "caption": "复盘图",
                          "alt": "增长复盘"
                        }
                      ]
                    }
                  }
                }
                """);
        TbJob latest = new TbJob();
        latest.setId(task.getId());
        latest.setCancelRequested(false);
        TbJob persisted = new TbJob();
        persisted.setId(task.getId());
        persisted.setType(task.getType());
        TbJob parent = new TbJob();
        parent.setId(900L);
        parent.setType("article_generate");
        parent.setOutputJson("{\"existing\":true,\"stage\":\"article\"}");

        InlineImageGenerationResult generationResult = new InlineImageGenerationResult(
                "completed",
                1,
                1,
                0,
                List.of(new InlineImageGenerationItem("hero", "completed", "/material/images/hero.png", "增长复盘", "复盘图", "")),
                "正文配图已生成",
                "<p>正文</p><figure>图</figure>"
        );
        when(jobMapper.selectById(501L)).thenReturn(latest, persisted);
        when(jobMapper.selectById(900L)).thenReturn(parent);
        when(articleMediaService.generatePlannedInlineImagesForArticle(
                eq(801L),
                any(ArticleContentPlanSnapshot.class),
                any(ArticleMediaService.InlineImageProgressSink.class))
        ).thenReturn(generationResult);

        service().executeClaimedJob(task);

        ArgumentCaptor<ArticleContentPlanSnapshot> planCaptor = ArgumentCaptor.forClass(ArticleContentPlanSnapshot.class);
        verify(articleMediaService).generatePlannedInlineImagesForArticle(
                eq(801L),
                planCaptor.capture(),
                any(ArticleMediaService.InlineImageProgressSink.class));
        ArticleContentPlanSnapshot snapshot = planCaptor.getValue();
        assertThat(snapshot.sections()).hasSize(1);
        assertThat(snapshot.inlineImages()).hasSize(1);
        assertThat(snapshot.inlineImages().get(0).imageId()).isEqualTo("hero");
        assertThat(snapshot.inlineImages().get(0).prompt()).isEqualTo("一张增长复盘配图");
        assertThat(snapshot.inlineImages().get(0).sectionHeading()).isEqualTo("开头");

        ArgumentCaptor<TbJob> taskCaptor = ArgumentCaptor.forClass(TbJob.class);
        verify(jobMapper, times(2)).updateById(taskCaptor.capture());
        TbJob updatedTask = taskCaptor.getAllValues().stream()
                .filter(item -> Long.valueOf(501L).equals(item.getId()))
                .findFirst()
                .orElseThrow();
        assertThat(updatedTask.getStatus()).isEqualTo("completed");
        assertThat(updatedTask.getMessage()).isEqualTo("正文配图已生成");
        JsonNode output = OBJECT_MAPPER.readTree(updatedTask.getOutputJson());
        assertThat(output.path("stage").asText()).isEqualTo("inline_images");
        assertThat(output.path("article_id").asLong()).isEqualTo(801L);
        assertThat(output.path("partial_content").asText()).contains("<figure>图</figure>");
        assertThat(output.path("inline_images").path("items").get(0).path("url").asText()).isEqualTo("/material/images/hero.png");

        TbJob updatedParent = taskCaptor.getAllValues().stream()
                .filter(item -> Long.valueOf(900L).equals(item.getId()))
                .findFirst()
                .orElseThrow();
        JsonNode parentOutput = OBJECT_MAPPER.readTree(updatedParent.getOutputJson());
        assertThat(parentOutput.path("existing").asBoolean()).isTrue();
        assertThat(parentOutput.path("stage").asText()).isEqualTo("article");
        assertThat(parentOutput.path("inline_images").path("status").asText()).isEqualTo("completed");
        assertThat(parentOutput.has("content_plan")).isFalse();

        ArgumentCaptor<JsonNode> factOutput = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobPlatformFactService).recordFinalJobFacts(eq(updatedTask), factOutput.capture(), eq("正文配图已生成"));
        assertThat(factOutput.getValue().path("inline_images").path("items").get(0).path("image_id").asText()).isEqualTo("hero");
    }

    private ArticleInlineImageJobService service() {
        return new ArticleInlineImageJobService(
                jobMapper,
                jobCenterService,
                articleMediaService,
                jobPlatformFactService
        );
    }
}
