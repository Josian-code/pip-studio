package com.pip.studio.common.util;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.result.PageResponseVO;

import java.util.List;

public class PageUtils {

    /**
     * 创建 MyBatis Plus 分页对象。
     *
     * @param pageNumber 页码
     * @param pageSize   每页数量
     * @return 分页对象
     */
    public static <T> Page<T> createPage(Integer pageNumber, Integer pageSize) {
        if (pageNumber != null && pageSize != null && pageNumber >= 0 && pageSize > 0) {
            return new Page<>(pageNumber, pageSize);
        }
        // 默认返回不分页（查全部）
        return new Page<>(0, -1);
    }

    /**
     * 将 MyBatis Plus 分页结果转换为统一分页响应。
     *
     * @param page MyBatis Plus 分页结果
     * @return 统一分页响应
     */
    public static <T> PageResponseVO<T> convert2PageResponseVO(Page<T> page) {
        PageResponseVO<T> pageResponseVO = new PageResponseVO<>();
        pageResponseVO.setRecords(page.getRecords());
        pageResponseVO.setTotalCount(page.getTotal());
        return pageResponseVO;
    }

    /**
     * 将已有分页响应转换为目标记录类型。
     *
     * @param page        原分页响应
     * @param targetClass 目标记录类型
     * @return 转换后的分页响应
     */
    public static <T> PageResponseVO<T> convert2PageResponseVO(PageResponseVO<?> page, Class<T> targetClass) {
        PageResponseVO<T> pageResponseVO = new PageResponseVO<>();
        pageResponseVO.setTotalCount(page.getTotalCount());
        List<T> convertedList = BeanUtil.copyToList(page.getRecords(), targetClass);
        pageResponseVO.setRecords(convertedList);
        return pageResponseVO;
    }

    /**
     * 将 MyBatis Plus 分页结果转换为目标记录类型。
     *
     * @param page        MyBatis Plus 分页结果
     * @param targetClass 目标记录类型
     * @return 转换后的分页响应
     */
    public static <T> PageResponseVO<T> convert2PageResponseVO(Page<?> page, Class<T> targetClass) {
        PageResponseVO<T> pageResponseVO = new PageResponseVO<>();
        pageResponseVO.setTotalCount(page.getTotal());
        List<T> convertedList = BeanUtil.copyToList(page.getRecords(), targetClass);
        pageResponseVO.setRecords(convertedList);
        return pageResponseVO;
    }

}
