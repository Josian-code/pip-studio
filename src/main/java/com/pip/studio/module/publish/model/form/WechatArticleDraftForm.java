package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

/**
 * 公众号文章草稿提交请求。
 */
@Data
@Schema(name = "WechatArticleDraftForm", description = "公众号文章草稿提交请求")
public class WechatArticleDraftForm {

    @NotBlank
    @Schema(description = "发布标题", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @Schema(description = "发布摘要")
    private String summary;

    @Schema(description = "已批准的 Command ID")
    private Long commandId;

    @Schema(description = "封面文件")
    private MultipartFile coverFile;
}
