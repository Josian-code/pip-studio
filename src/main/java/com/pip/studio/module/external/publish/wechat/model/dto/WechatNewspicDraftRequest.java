package com.pip.studio.module.external.publish.wechat.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import java.nio.file.Path;
import java.util.List;

/**
 * 微信公众号图片草稿创建请求。
 *
 * @param appid      平台 AppID
 * @param secret     平台 Secret
 * @param title      草稿标题
 * @param imagePaths 待上传图片本地路径列表
 * @param content    草稿正文
 * @param credentialContext 实际读取凭据的空间、账号与版本，不允许空值兜底
 */
public record WechatNewspicDraftRequest(
        String appid,
        @JsonIgnore String secret,
        String title,
        List<Path> imagePaths,
        String content,
        PlatformCredentialContextDTO credentialContext
) {
    /** 外部协议请求不得通过日志输出秘密、正文或本地媒体路径。 */
    @Override
    public String toString() {
        return "WechatNewspicDraftRequest[redacted]";
    }
}
