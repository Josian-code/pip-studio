package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 发布计划的可恢复执行类型；适配器执行器按此类型读取冻结包。 */
@Getter
@RequiredArgsConstructor
public enum PublishJobTypeEnum {
    PLAN_TARGET_DELIVER("publish.plan.target.deliver", "执行发布计划目标");

    /** 持久化任务类型。 */
    private final String value;
    /** 任务中文名称。 */
    private final String desc;

    /** 发布目标任务的永久键前缀；确认入队和结果读取共用，不能按账号模糊匹配。 */
    private static final String PLAN_TARGET_JOB_PREFIX = "publish-plan-target:";

    /** 构造明确计划、目标及冻结版本的任务键；调用方负责校验归属和正数 ID。 */
    public static String targetJobKey(Long planId, Long targetId, Long packageVersionId) {
        return PLAN_TARGET_JOB_PREFIX + planId + ":" + targetId + ":" + packageVersionId;
    }

    /** 判断是否属于发布任务。 */
    public static boolean isPublishJob(String value) {
        return PLAN_TARGET_DELIVER.value.equals(value);
    }
}
