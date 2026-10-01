package com.pip.studio.module.material.service;

import com.pip.studio.module.material.model.dto.MaterialSourceParseRequest;
import com.pip.studio.module.material.model.dto.MaterialSourceParseResult;

/**
 * 资料读取器扩展接口。解析器只能读取已经过 Workspace 权限和对象 Key 校验的临时文件。
 */
public interface MaterialSourceParser {

    /**
     * 判断解析器是否能处理服务端检测到的文件。
     *
     * @param request 已校验的资料请求
     * @return 能处理时返回 true
     */
    boolean supports(MaterialSourceParseRequest request);

    /**
     * 解析资料，不访问网络、不写入业务数据库。
     *
     * @param request 已校验的资料请求
     * @return 解析结果
     */
    MaterialSourceParseResult parse(MaterialSourceParseRequest request);
}
