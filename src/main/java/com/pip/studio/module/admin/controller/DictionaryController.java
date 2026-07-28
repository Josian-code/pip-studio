package com.pip.studio.module.admin.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.admin.model.form.DictDataCreateForm;
import com.pip.studio.module.admin.model.form.DictDataUpdateForm;
import com.pip.studio.module.admin.model.form.DictTypeCreateForm;
import com.pip.studio.module.admin.model.form.DictTypeUpdateForm;
import com.pip.studio.module.admin.model.vo.DictDataVO;
import com.pip.studio.module.admin.model.vo.DictTypeDetailVO;
import com.pip.studio.module.admin.model.vo.DictTypeVO;
import com.pip.studio.module.admin.service.AdminAccessService;
import com.pip.studio.module.admin.service.DictionaryService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 系统字典接口。
 */
@Tag(name = "系统字典", description = "字典类型、字典数据管理和业务字典查询")
@RestController
@RequestMapping("/dictionary")
@RequiredArgsConstructor
public class DictionaryController {

    private final UserService userService;
    private final AdminAccessService adminAccessService;
    private final DictionaryService dictionaryService;

    /**
     * 分页查询字典类型。
     *
     * @param pageNumber     页码
     * @param pageSize       每页数量
     * @param dictTypeName   字典类型名称关键词
     * @param dictTypeEnName 字典类型英文编码关键词
     * @param session        当前 HTTP 会话
     * @return 字典类型分页
     */
    @Operation(summary = "分页查询字典类型")
    @GetMapping("/getDictTypeList")
    public BaseResult<PageResponseVO<DictTypeVO>> getDictTypeList(
            @RequestParam(defaultValue = "1") Integer pageNumber,
            @RequestParam(defaultValue = "10") Integer pageSize,
            @RequestParam(required = false) String dictTypeName,
            @RequestParam(required = false) String dictTypeEnName,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(
                dictionaryService.getDictTypeList(pageNumber, pageSize, dictTypeName, dictTypeEnName)
        );
    }

    /**
     * 查询字典类型详情。
     *
     * @param dictTypeId 字典类型 ID
     * @param session    当前 HTTP 会话
     * @return 字典类型详情
     */
    @Operation(summary = "查询字典类型详情")
    @GetMapping("/getDictTypeDetail")
    public BaseResult<DictTypeDetailVO> getDictTypeDetail(
            @RequestParam Long dictTypeId,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(dictionaryService.getDictTypeDetail(dictTypeId));
    }

    /**
     * 新增字典类型。
     *
     * @param form    新增请求
     * @param session 当前 HTTP 会话
     * @return 空成功响应
     */
    @Operation(summary = "新增字典类型")
    @PostMapping("/addDictTypeVO")
    public BaseResult<?> addDictType(
            @RequestBody @Valid DictTypeCreateForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        dictionaryService.addDictType(form);
        return BaseResultFactory.creatEmptySuccessResult();
    }

    /**
     * 修改字典类型。
     *
     * @param form    修改请求
     * @param session 当前 HTTP 会话
     * @return 空成功响应
     */
    @Operation(summary = "修改字典类型")
    @PostMapping("/updateDictType")
    public BaseResult<?> updateDictType(
            @RequestBody @Valid DictTypeUpdateForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        dictionaryService.updateDictType(form);
        return BaseResultFactory.creatEmptySuccessResult();
    }

    /**
     * 删除字典类型及其字典数据。
     *
     * @param dictTypeId 字典类型 ID
     * @param session    当前 HTTP 会话
     * @return 空成功响应
     */
    @Operation(summary = "删除字典类型")
    @PostMapping("/deleteDictType")
    public BaseResult<?> deleteDictType(
            @RequestParam Long dictTypeId,
            HttpSession session
    ) {
        requireAdmin(session);
        dictionaryService.deleteDictType(dictTypeId);
        return BaseResultFactory.creatEmptySuccessResult();
    }

    /**
     * 新增字典数据。
     *
     * @param form    新增请求
     * @param session 当前 HTTP 会话
     * @return 空成功响应
     */
    @Operation(summary = "新增字典数据")
    @PostMapping("/addDictData")
    public BaseResult<?> addDictData(
            @RequestBody @Valid DictDataCreateForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        dictionaryService.addDictData(form);
        return BaseResultFactory.creatEmptySuccessResult();
    }

    /**
     * 修改字典数据。
     *
     * @param form    修改请求
     * @param session 当前 HTTP 会话
     * @return 空成功响应
     */
    @Operation(summary = "修改字典数据")
    @PostMapping("/updateDictDataVO")
    public BaseResult<?> updateDictData(
            @RequestBody @Valid DictDataUpdateForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        dictionaryService.updateDictData(form);
        return BaseResultFactory.creatEmptySuccessResult();
    }

    /**
     * 删除字典数据。
     *
     * @param dictDataId 字典数据 ID
     * @param session    当前 HTTP 会话
     * @return 空成功响应
     */
    @Operation(summary = "删除字典数据")
    @PostMapping("/deleteDictDataVO")
    public BaseResult<?> deleteDictData(
            @RequestParam Long dictDataId,
            HttpSession session
    ) {
        requireAdmin(session);
        dictionaryService.deleteDictData(dictDataId);
        return BaseResultFactory.creatEmptySuccessResult();
    }

    /**
     * 根据字典类型英文编码查询字典数据。
     *
     * @param dictTypeEnName 字典类型英文编码
     * @return 字典数据列表
     */
    @Operation(summary = "根据字典类型英文编码查询字典数据")
    @GetMapping("/getDictDataListByTypeEnName")
    public BaseResult<List<DictDataVO>> getDictDataListByTypeEnName(
            @RequestParam String dictTypeEnName
    ) {
        return BaseResultFactory.creatSuccessResult(
                dictionaryService.getDictDataListByTypeEnName(dictTypeEnName)
        );
    }

    private void requireAdmin(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        adminAccessService.requireAdmin(user);
    }
}
