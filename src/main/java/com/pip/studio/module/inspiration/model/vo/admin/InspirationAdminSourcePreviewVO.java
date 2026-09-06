package com.pip.studio.module.inspiration.model.vo.admin;

import com.pip.studio.module.inspiration.model.vo.InspirationSourceSampleVO;

import java.util.List;

public record InspirationAdminSourcePreviewVO(
        String status, String normalizedUrl, String suggestedName,
        String configJson, List<InspirationSourceSampleVO> samples
) {
}
