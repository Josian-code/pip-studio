package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import org.springframework.stereotype.Component;

/**
 * 统一创作入口迁移后的旧写入口边界。
 *
 * <p>历史 Service、Worker、迁移和只读恢复仍需保留；外部旧写接口不能再创建
 * 第二套新的 Brief、作品或生成任务事实。</p>
 */
@Component
public class CreativeLegacyEntryGuard {

    /**
     * 拒绝从旧创作接口开始新的业务写入。
     */
    public void rejectWrite() {
        throw new BusinessException(Code.CREATIVE_LEGACY_ENTRY_RETIRED);
    }
}
