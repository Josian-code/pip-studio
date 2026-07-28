package com.pip.studio.module.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.entity.TbDictData;
import com.pip.studio.module.admin.entity.TbDictType;
import com.pip.studio.module.admin.mapper.TbDictDataMapper;
import com.pip.studio.module.admin.mapper.TbDictTypeMapper;
import com.pip.studio.module.admin.model.form.DictDataCreateForm;
import com.pip.studio.module.admin.model.form.DictTypeCreateForm;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DictionaryServiceTest {

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        initTableInfo(TbDictType.class);
        initTableInfo(TbDictData.class);
    }

    @Mock
    private TbDictTypeMapper dictTypeMapper;
    @Mock
    private TbDictDataMapper dictDataMapper;

    @Test
    void addDictTypeNormalizesCodeAndPersistsType() {
        when(dictTypeMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        DictTypeCreateForm form = new DictTypeCreateForm();
        form.setDictTypeName("内容类型");
        form.setDictTypeEnName("content_type");
        form.setDictTypeDesc("创作内容类型");

        service().addDictType(form);

        ArgumentCaptor<TbDictType> captor = ArgumentCaptor.forClass(TbDictType.class);
        verify(dictTypeMapper).insert(captor.capture());
        assertThat(captor.getValue().getDictTypeName()).isEqualTo("内容类型");
        assertThat(captor.getValue().getDictTypeEnName()).isEqualTo("CONTENT_TYPE");
        assertThat(captor.getValue().getDictTypeDesc()).isEqualTo("创作内容类型");
    }

    @Test
    void getDictDataListByTypeCodeReturnsTypedValues() {
        TbDictType type = type(10L, "CONTENT_TYPE");
        when(dictTypeMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(type);
        when(dictDataMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(
                data(101L, 10L, "文章", 1),
                data(102L, 10L, "图文", 2)
        ));

        assertThat(service().getDictDataListByTypeEnName("content_type"))
                .extracting("dictName", "dictValue")
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("文章", 1),
                        org.assertj.core.groups.Tuple.tuple("图文", 2)
                );
    }

    @Test
    void addDictDataRejectsDuplicateValueWithinType() {
        when(dictTypeMapper.selectById(10L)).thenReturn(type(10L, "CONTENT_TYPE"));
        when(dictDataMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(1L);
        DictDataCreateForm form = new DictDataCreateForm();
        form.setDictTypeId(10L);
        form.setDictName("文章");
        form.setDictValue(1);

        assertThatThrownBy(() -> service().addDictData(form))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void deleteDictTypeRemovesDataBeforeType() {
        when(dictTypeMapper.selectById(10L)).thenReturn(type(10L, "CONTENT_TYPE"));

        service().deleteDictType(10L);

        verify(dictDataMapper).delete(any(LambdaQueryWrapper.class));
        verify(dictTypeMapper).deleteById(10L);
    }

    private DictionaryService service() {
        return new DictionaryService(dictTypeMapper, dictDataMapper);
    }

    private static TbDictType type(Long id, String code) {
        TbDictType type = new TbDictType();
        type.setId(id);
        type.setDictTypeName("内容类型");
        type.setDictTypeEnName(code);
        type.setDictTypeDesc("说明");
        return type;
    }

    private static TbDictData data(Long id, Long typeId, String name, Integer value) {
        TbDictData data = new TbDictData();
        data.setId(id);
        data.setDictTypeId(typeId);
        data.setDictName(name);
        data.setDictValue(value);
        return data;
    }

    private static void initTableInfo(Class<?> entityClass) {
        if (TableInfoHelper.getTableInfo(entityClass) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entityClass);
        }
    }
}
