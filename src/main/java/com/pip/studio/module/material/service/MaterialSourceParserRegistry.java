package com.pip.studio.module.material.service;

import com.pip.studio.module.material.model.dto.MaterialSourceParseRequest;
import com.pip.studio.module.material.model.dto.MaterialSourceParseResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 资料解析器注册表。新增格式只需增加 material 内的读取器，不复制上传和权限链路。
 */
@Service
@RequiredArgsConstructor
public class MaterialSourceParserRegistry {

    private final List<MaterialSourceParser> parsers;

    /**
     * 选择唯一适用的读取器。
     *
     * @param request 已校验的解析请求
     * @return 解析结果；没有读取器时返回明确 unsupported
     */
    public MaterialSourceParseResult parse(MaterialSourceParseRequest request) {
        for (MaterialSourceParser parser : parsers) {
            if (parser.supports(request)) {
                return parser.parse(request);
            }
        }
        return MaterialSourceParseResult.unsupported(
                request.detectedType(), "当前资料格式没有已部署的解析器。");
    }
}
