package com.pip.studio.module.publish.model.dto;

import com.pip.studio.module.publish.model.vo.PublishAttemptVO;
import com.pip.studio.module.publish.model.vo.PublishDraftVO;
import com.pip.studio.module.publish.model.vo.PublishPackageVO;
import com.pip.studio.module.publish.model.vo.PublishReceiptVO;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 发布包详情内部传输对象。
 */
@Value
@Builder
public class PublishDetail {

    PublishPackageVO publishPackage;

    List<PublishAttemptVO> attempts;

    List<PublishDraftVO> drafts;

    List<PublishReceiptVO> receipts;

}
