package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.material.service.ArticleMediaService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArticleCoverJobServiceTest {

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
    void executeClaimedJobWritesCoverOutputAndJobFactPayload() throws Exception {
        TbJob task = new TbJob();
        task.setId(41L);
        task.setType("cover_generate");
        task.setInputJson("""
                {"article_id":801,"prompt_hint":"极简封面","title_override":"增长复盘"}
                """);
        TbJob latest = new TbJob();
        latest.setId(task.getId());
        latest.setCancelRequested(false);
        TbJob persisted = new TbJob();
        persisted.setId(task.getId());
        persisted.setType(task.getType());
        when(articleMediaService.generateCoverForArticle(801L, "极简封面", "增长复盘"))
                .thenReturn("pipfile/100/article-cover-generated/2026/07/10/cover.png");
        when(jobMapper.selectById(task.getId())).thenReturn(latest, persisted);

        service().executeClaimedJob(task);

        ArgumentCaptor<TbJob> taskCaptor = ArgumentCaptor.forClass(TbJob.class);
        verify(jobMapper).updateById(taskCaptor.capture());
        TbJob updated = taskCaptor.getValue();
        assertThat(updated.getStatus()).isEqualTo("completed");
        JsonNode output = OBJECT_MAPPER.readTree(updated.getOutputJson());
        assertThat(output.path("article_id").asLong()).isEqualTo(801L);
        assertThat(output.path("cover_path").asText())
                .isEqualTo("pipfile/100/article-cover-generated/2026/07/10/cover.png");

        ArgumentCaptor<JsonNode> factOutput = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobPlatformFactService).recordFinalJobFacts(eq(updated), factOutput.capture(), eq("封面图已生成"));
        assertThat(factOutput.getValue().path("article_id").asLong()).isEqualTo(801L);
        assertThat(factOutput.getValue().path("cover_path").asText())
                .isEqualTo("pipfile/100/article-cover-generated/2026/07/10/cover.png");
    }

    private ArticleCoverJobService service() {
        return new ArticleCoverJobService(
                jobMapper,
                articleMediaService,
                jobCenterService,
                jobPlatformFactService
        );
    }
}
