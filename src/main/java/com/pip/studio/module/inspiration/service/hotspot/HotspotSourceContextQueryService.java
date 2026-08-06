package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotSourceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 归一化热点主来源上下文查询服务。
 */
@Service
@RequiredArgsConstructor
public class HotspotSourceContextQueryService {

    private final TbInspirationChannelItemMapper channelItemMapper;

    /**
     * 按归一化热点主渠道事实读取来源上下文。
     *
     * @param hotspot 归一化热点
     * @return 主渠道内容、渠道和平台；关联缺失时返回已读取的部分上下文
     */
    public HotspotSourceContext findPrimarySource(TbHotspotItem hotspot) {
        if (hotspot == null || hotspot.getPrimaryChannelItemId() == null) {
            return HotspotSourceContext.empty();
        }
        HotspotSourceContext sourceContext = channelItemMapper.selectHotspotSourceContext(hotspot.getPrimaryChannelItemId());
        return sourceContext == null ? HotspotSourceContext.empty() : sourceContext;
    }
}
