package com.pip.studio.module.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.admin.entity.TbDictData;
import com.pip.studio.module.admin.entity.TbDictType;
import com.pip.studio.module.admin.mapper.TbDictDataMapper;
import com.pip.studio.module.admin.mapper.TbDictTypeMapper;
import com.pip.studio.module.admin.model.form.DictDataCreateForm;
import com.pip.studio.module.admin.model.form.DictDataUpdateForm;
import com.pip.studio.module.admin.model.form.DictTypeCreateForm;
import com.pip.studio.module.admin.model.form.DictTypeUpdateForm;
import com.pip.studio.module.admin.model.vo.DictDataVO;
import com.pip.studio.module.admin.model.vo.DictTypeDetailVO;
import com.pip.studio.module.admin.model.vo.DictTypeVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

import static com.pip.studio.common.util.TextValues.trimToEmpty;

/**
 * 系统字典服务，负责字典类型和字典数据的管理与查询。
 */
@Service
@RequiredArgsConstructor
public class DictionaryService {

    /**
     * 字典列表默认页码。
     */
    private static final int DEFAULT_PAGE_NUMBER = 1;
    /**
     * 字典列表默认每页数量。
     */
    private static final int DEFAULT_PAGE_SIZE = 10;
    /**
     * 字典列表单页最大数量。
     */
    private static final int MAX_PAGE_SIZE = 100;

    private final TbDictTypeMapper dictTypeMapper;
    private final TbDictDataMapper dictDataMapper;

    /**
     * 分页查询字典类型。
     *
     * @param pageNumber     页码，从 1 开始
     * @param pageSize       每页数量，最大 100
     * @param dictTypeName   字典类型名称关键词
     * @param dictTypeEnName 字典类型英文编码关键词
     * @return 字典类型分页
     */
    public PageResponseVO<DictTypeVO> getDictTypeList(
            Integer pageNumber,
            Integer pageSize,
            String dictTypeName,
            String dictTypeEnName
    ) {
        Page<TbDictType> page = new Page<>(normalizePageNumber(pageNumber), normalizePageSize(pageSize));
        LambdaQueryWrapper<TbDictType> query = new LambdaQueryWrapper<TbDictType>()
                .like(!trimToEmpty(dictTypeName).isBlank(), TbDictType::getDictTypeName, trimToEmpty(dictTypeName))
                .like(!trimToEmpty(dictTypeEnName).isBlank(), TbDictType::getDictTypeEnName, trimToEmpty(dictTypeEnName))
                .orderByDesc(TbDictType::getCreateTime)
                .orderByDesc(TbDictType::getId);
        Page<TbDictType> result = dictTypeMapper.selectPage(page, query);
        return new PageResponseVO<>(result.getRecords().stream().map(this::toTypeVO).toList(), result.getTotal());
    }

    /**
     * 查询字典类型及其字典数据。
     *
     * @param dictTypeId 字典类型 ID
     * @return 字典类型详情
     */
    public DictTypeDetailVO getDictTypeDetail(Long dictTypeId) {
        TbDictType type = requireType(dictTypeId);
        return DictTypeDetailVO.builder()
                .id(type.getId())
                .dictTypeName(type.getDictTypeName())
                .dictTypeEnName(type.getDictTypeEnName())
                .dictTypeDesc(type.getDictTypeDesc())
                .dictDataList(listDataByTypeId(type.getId()))
                .build();
    }

    /**
     * 新增字典类型。
     *
     * @param form 新增请求
     */
    public void addDictType(DictTypeCreateForm form) {
        String typeCode = normalizeTypeCode(form.getDictTypeEnName());
        assertTypeCodeAvailable(typeCode, null);
        TbDictType type = new TbDictType();
        type.setDictTypeName(trimToEmpty(form.getDictTypeName()));
        type.setDictTypeEnName(typeCode);
        type.setDictTypeDesc(trimToEmpty(form.getDictTypeDesc()));
        dictTypeMapper.insert(type);
    }

    /**
     * 修改字典类型。
     *
     * @param form 修改请求
     */
    public void updateDictType(DictTypeUpdateForm form) {
        TbDictType type = requireType(form.getDictTypeId());
        String typeCode = normalizeTypeCode(form.getDictTypeEnName());
        assertTypeCodeAvailable(typeCode, type.getId());
        type.setDictTypeName(trimToEmpty(form.getDictTypeName()));
        type.setDictTypeEnName(typeCode);
        type.setDictTypeDesc(trimToEmpty(form.getDictTypeDesc()));
        dictTypeMapper.updateById(type);
    }

    /**
     * 删除字典类型及其全部字典数据。
     *
     * @param dictTypeId 字典类型 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteDictType(Long dictTypeId) {
        TbDictType type = requireType(dictTypeId);
        dictDataMapper.delete(new LambdaQueryWrapper<TbDictData>()
                .eq(TbDictData::getDictTypeId, type.getId()));
        dictTypeMapper.deleteById(type.getId());
    }

    /**
     * 新增字典数据。
     *
     * @param form 新增请求
     */
    public void addDictData(DictDataCreateForm form) {
        requireType(form.getDictTypeId());
        assertDataValueAvailable(form.getDictTypeId(), form.getDictValue(), null);
        TbDictData data = new TbDictData();
        data.setDictName(trimToEmpty(form.getDictName()));
        data.setDictValue(form.getDictValue());
        data.setDictTypeId(form.getDictTypeId());
        dictDataMapper.insert(data);
    }

    /**
     * 修改字典数据。
     *
     * @param form 修改请求
     */
    public void updateDictData(DictDataUpdateForm form) {
        TbDictData data = requireData(form.getDictDataId());
        requireType(form.getDictTypeId());
        assertDataValueAvailable(form.getDictTypeId(), form.getDictValue(), data.getId());
        data.setDictName(trimToEmpty(form.getDictName()));
        data.setDictValue(form.getDictValue());
        data.setDictTypeId(form.getDictTypeId());
        dictDataMapper.updateById(data);
    }

    /**
     * 删除字典数据。
     *
     * @param dictDataId 字典数据 ID
     */
    public void deleteDictData(Long dictDataId) {
        TbDictData data = requireData(dictDataId);
        dictDataMapper.deleteById(data.getId());
    }

    /**
     * 根据字典类型英文编码查询字典数据。
     *
     * @param dictTypeEnName 字典类型英文编码
     * @return 按字典值和 ID 升序排列的字典数据
     */
    public List<DictDataVO> getDictDataListByTypeEnName(String dictTypeEnName) {
        TbDictType type = findTypeByCode(normalizeTypeCode(dictTypeEnName));
        if (type == null) {
            throw new BusinessException(Code.DICTIONARY_TYPE_NOT_FOUND);
        }
        return listDataByTypeId(type.getId());
    }

    private List<DictDataVO> listDataByTypeId(Long dictTypeId) {
        return dictDataMapper.selectList(new LambdaQueryWrapper<TbDictData>()
                        .eq(TbDictData::getDictTypeId, dictTypeId)
                        .orderByAsc(TbDictData::getDictValue)
                        .orderByAsc(TbDictData::getId))
                .stream()
                .map(this::toDataVO)
                .toList();
    }

    private TbDictType requireType(Long dictTypeId) {
        if (dictTypeId == null) {
            throw new BusinessException(Code.DICTIONARY_TYPE_NOT_FOUND);
        }
        TbDictType type = dictTypeMapper.selectById(dictTypeId);
        if (type == null) {
            throw new BusinessException(Code.DICTIONARY_TYPE_NOT_FOUND);
        }
        return type;
    }

    private TbDictData requireData(Long dictDataId) {
        if (dictDataId == null) {
            throw new BusinessException(Code.DICTIONARY_DATA_NOT_FOUND);
        }
        TbDictData data = dictDataMapper.selectById(dictDataId);
        if (data == null) {
            throw new BusinessException(Code.DICTIONARY_DATA_NOT_FOUND);
        }
        return data;
    }

    private void assertTypeCodeAvailable(String typeCode, Long excludedTypeId) {
        TbDictType existing = findTypeByCode(typeCode);
        if (existing != null && !existing.getId().equals(excludedTypeId)) {
            throw new BusinessException(Code.DICTIONARY_TYPE_CODE_EXISTS);
        }
    }

    private void assertDataValueAvailable(Long dictTypeId, Integer dictValue, Long excludedDataId) {
        Long count = dictDataMapper.selectCount(new LambdaQueryWrapper<TbDictData>()
                .eq(TbDictData::getDictTypeId, dictTypeId)
                .eq(TbDictData::getDictValue, dictValue)
                .ne(excludedDataId != null, TbDictData::getId, excludedDataId));
        if (count != null && count > 0L) {
            throw new BusinessException(Code.DICTIONARY_DATA_VALUE_EXISTS);
        }
    }

    private TbDictType findTypeByCode(String typeCode) {
        if (typeCode.isBlank()) {
            return null;
        }
        return dictTypeMapper.selectOne(new LambdaQueryWrapper<TbDictType>()
                .eq(TbDictType::getDictTypeEnName, typeCode)
                .last("limit 1"));
    }

    private DictTypeVO toTypeVO(TbDictType type) {
        return DictTypeVO.builder()
                .id(type.getId())
                .dictTypeName(type.getDictTypeName())
                .dictTypeEnName(type.getDictTypeEnName())
                .dictTypeDesc(type.getDictTypeDesc())
                .build();
    }

    private DictDataVO toDataVO(TbDictData data) {
        return DictDataVO.builder()
                .id(data.getId())
                .dictName(data.getDictName())
                .dictValue(data.getDictValue())
                .dictTypeId(data.getDictTypeId())
                .build();
    }

    private long normalizePageNumber(Integer pageNumber) {
        return pageNumber == null || pageNumber < DEFAULT_PAGE_NUMBER ? DEFAULT_PAGE_NUMBER : pageNumber;
    }

    private long normalizePageSize(Integer pageSize) {
        if (pageSize == null || pageSize <= 0) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(pageSize, MAX_PAGE_SIZE);
    }

    private String normalizeTypeCode(String value) {
        return trimToEmpty(value).toUpperCase(Locale.ROOT);
    }
}
