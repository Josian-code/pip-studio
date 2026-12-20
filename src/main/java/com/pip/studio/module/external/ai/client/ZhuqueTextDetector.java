package com.pip.studio.module.external.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;

/** EdgeOne Makers 文本分类；固定供应商地址、不跟随跳转、不重试、不记录原稿与密钥。 */
@Component
@RequiredArgsConstructor
public class ZhuqueTextDetector {
    private static final URI ENDPOINT = URI.create("https://ai-gateway.edgeone.link/v1/providers/zhuque-text/classify");
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper mapper;

    public JsonNode detect(String text, String credential) {
        if (text.isBlank()) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var payload = mapper.createObjectNode().put("text", text).put("is_merge", true);
        var req = HttpRequest.newBuilder(ENDPOINT).timeout(Duration.ofSeconds(60)).header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + credential).POST(HttpRequest.BodyPublishers.ofString(payload.toString())).build();
        try {
            var res = ModelNetworkScope.http(http).send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) throw new BusinessException(Code.AIGC_DETECTION_FAILED);
            return report(mapper.readTree(res.body()));
        } catch (java.io.IOException e) { throw new BusinessException(Code.AIGC_DETECTION_FAILED); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new BusinessException(Code.AIGC_DETECTION_FAILED); }
    }

    JsonNode report(JsonNode raw) {
        if (raw == null || !"success".equals(raw.path("status").asText())) throw new BusinessException(Code.AIGC_DETECTION_FAILED);
        var confidence = raw.path("softmax_confidence");
        if (!ratio(confidence))
            throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
        var result = mapper.createObjectNode().put("score_source", "tencent_zhuque").put("label", "腾讯朱雀")
                .put("composite_score", Math.round(confidence.asDouble()*100));
        var parts = raw.path("labels_ratio");
        if (ratio(parts.path("0")) && ratio(parts.path("1")) && ratio(parts.path("2"))) {
            result.putObject("distribution").put("human", percent(parts.get("0")))
                    .put("ai", percent(parts.get("1"))).put("suspect", percent(parts.get("2")));
        }
        return result;
    }

    private static boolean ratio(JsonNode value) {
        return value.isNumber() && value.asDouble() >= 0 && value.asDouble() <= 1;
    }

    private static double percent(JsonNode value) { return Math.round(value.asDouble() * 10000) / 100.0; }
}
