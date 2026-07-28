package com.pip.studio.config.mybatis;

import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.pip.studio.common.util.SnowflakeIdWorker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 自定义id生成
 */
@Component
public class CustomIdGenerator implements IdentifierGenerator {
    @Autowired
    private SnowflakeIdWorker snowflakeIdWorker;

    /**
     * 生成实体主键 ID。
     *
     * @param entity 当前实体对象
     * @return 主键 ID
     */
    @Override
    public Long nextId(Object entity) {
        //根据bizKey调用分布式ID生成
        long id = snowflakeIdWorker.nextId();
        //返回生成的id值即可.
        return id;
    }
}
