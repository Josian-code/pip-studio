package com.pip.studio.common.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = false)
@Schema(name = "BaseEntity", description = "")
public class BaseEntity implements Serializable {

    /**
     * 实体序列化版本号。
     */
    private static final long serialVersionUID = 1L;

    @TableId(value = "f_id", type = IdType.ASSIGN_ID)
    private Long id;

    @TableField("f_refresh_time")
    private Long refreshTime;

    @TableField("f_version")
    @Version
    private Long version;

    @TableField("f_deleted")
    @TableLogic
    private Integer deleted;

    @TableField("f_create_time")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime createTime;

    @TableField(value = "f_update_time", update = "now()")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime updateTime;
}
