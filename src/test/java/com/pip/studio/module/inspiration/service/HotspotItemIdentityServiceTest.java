package com.pip.studio.module.inspiration.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.service.identity.HotspotItemIdentityService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotItemIdentityServiceTest {

    @Mock
    private TbHotspotItemMapper itemMapper;

    @Mock
    private TbInspirationChannelItemMapper channelItemMapper;

    @Mock
    private TbInspirationChannelMapper channelMapper;

    @BeforeEach
    void initMyBatisMetadata() {
        if (TableInfoHelper.getTableInfo(TbHotspotItem.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbHotspotItem.class);
        }
        if (TableInfoHelper.getTableInfo(TbInspirationChannelItem.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbInspirationChannelItem.class);
        }
    }

    @Test
    void resolveRequiredFindsItemByHotspotKeyWithoutExternalSideEffects() {
        when(itemMapper.selectList(any())).thenReturn(List.of(item()));

        TbHotspotItem resolved = service().resolveRequired(null, "hotspot:openai", "", "");

        assertThat(resolved.getId()).isEqualTo(101L);
        assertThat(resolved.getItemFingerprint()).isEqualTo("hotspot:openai");
        verify(itemMapper).selectList(any());
    }

    @Test
    void resolveRequiredFindsItemBySourceKeyAndSourceUrlReference() {
        TbInspirationChannelItem channelItem = new TbInspirationChannelItem();
        channelItem.setId(9001L);
        when(itemMapper.selectList(any())).thenReturn(List.of(item()));
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(11L);
        channel.setChannelKey("hacker-news");
        when(channelMapper.selectList(any())).thenReturn(List.of(channel));
        when(channelItemMapper.selectList(any())).thenReturn(List.of(channelItem));

        TbHotspotItem resolved = service().resolveRequired(null, "", "hacker-news", "https://example.com/openai-agent");

        assertThat(resolved.getId()).isEqualTo(101L);
        assertThat(resolved.getPrimaryChannelItemId()).isEqualTo(9001L);
        verify(channelMapper).selectList(any());
        verify(channelItemMapper).selectList(any());
    }

    @Test
    void resolveRequiredThrowsNotFoundWhenNoIdentityMatches() {
        assertThatThrownBy(() -> service().resolveRequired(null, "", "", ""))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.HOTSPOT_NOT_FOUND.getCode());
    }

    @Test
    void resolveRequiredFindsItemByNonPrimarySourceChannelItem() {
        TbInspirationChannelItem channelItem = new TbInspirationChannelItem();
        channelItem.setId(9002L);
        when(channelMapper.selectList(any())).thenReturn(List.of(channel()));
        when(channelItemMapper.selectList(any())).thenReturn(List.of(channelItem));
        when(itemMapper.selectList(any())).thenReturn(List.of());
        when(itemMapper.selectLatestBySourceChannelItemId(9002L)).thenReturn(item());

        TbHotspotItem resolved = service().resolveRequired(
                null,
                "",
                "hacker-news",
                "https://example.com/openai-agent"
        );

        assertThat(resolved.getId()).isEqualTo(101L);
        verify(itemMapper).selectLatestBySourceChannelItemId(9002L);
    }

    private HotspotItemIdentityService service() {
        return new HotspotItemIdentityService(itemMapper, channelItemMapper, channelMapper);
    }

    private TbInspirationChannel channel() {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(11L);
        channel.setChannelKey("hacker-news");
        return channel;
    }

    private TbHotspotItem item() {
        TbHotspotItem item = new TbHotspotItem();
        item.setId(101L);
        item.setItemFingerprint("hotspot:openai");
        item.setHotspotKey("hotspot:openai");
        item.setPrimaryChannelItemId(9001L);
        item.setSourceChannelItemIdsJson("[9001,9002]");
        return item;
    }
}
