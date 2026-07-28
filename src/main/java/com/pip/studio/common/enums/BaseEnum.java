package com.pip.studio.common.enums;

import com.baomidou.mybatisplus.annotation.IEnum;

public interface BaseEnum extends IEnum<Integer> {

    /**
     * 获取枚举值
     *
     * @return 枚举值
     */
    Integer getValue();

    /**
     * 获取枚举描述
     *
     * @return 枚举描述
     */
    String getDesc();

    /**
     * 根据值获取枚举实例
     *
     * @param value 枚举值
     * @return 枚举实例
     */
    static <E extends BaseEnum> E getByValue(Class<E> enumClass, Integer value) {
        for (E enumConstant : enumClass.getEnumConstants()) {
            if (enumConstant.getValue().equals(value)) {
                return enumConstant;
            }
        }
        return null;
    }
}
