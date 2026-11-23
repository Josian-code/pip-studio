package com.pip.studio.module.external.ai.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ZhuqueTextDetectorTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final ZhuqueTextDetector detector = new ZhuqueTextDetector(mapper);

    @Test void acceptsOfficialSampleAndKeepsZeroAsAResult() throws Exception {
        var report = detector.report(mapper.readTree("""
                {"status":"success","softmax_confidence":0.0019,"ratio_confidence":0,
                 "labels_ratio":{"0":1,"1":0,"2":0},"segment_labels":[{"text":"hello world","label":0,"conf":0.0019}]}
                """));
        assertThat(report.path("composite_score").intValue()).isZero();
        assertThat(report.at("/distribution/human").doubleValue()).isEqualTo(100);
        assertThat(report.path("score_source").asText()).isEqualTo("tencent_zhuque");
        assertThat(report.toString()).doesNotContain("hello world");
    }

    @Test void invalidOrUnsuccessfulResponseIsNeverAZeroScore() throws Exception {
        for (String raw : new String[]{"{}", "{\"status\":\"success\"}", "{\"status\":\"error\",\"softmax_confidence\":0}",
                "{\"status\":\"success\",\"softmax_confidence\":2}"}) {
            var parsed = mapper.readTree(raw);
            assertThatThrownBy(() -> detector.report(parsed)).isInstanceOf(BusinessException.class);
        }
    }
}
