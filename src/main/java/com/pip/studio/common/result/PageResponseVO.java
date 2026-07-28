package com.pip.studio.common.result;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class PageResponseVO<T> {

    private List<T> records;

    private Long totalCount;

    /**
     * 创建空分页响应。
     *
     * @return 空分页响应
     */
    public static PageResponseVO empty() {
        PageResponseVO pageResponseVO = new PageResponseVO();
        pageResponseVO.setRecords(new ArrayList<>());
        pageResponseVO.setTotalCount(0L);
        return pageResponseVO;
    }
}
