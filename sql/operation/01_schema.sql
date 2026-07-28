-- Pip Studio operation schema.
-- Module: 运营复盘模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_growth_goal (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_goal_type varchar(64), -- 目标类型
    f_title text, -- 目标标题
    f_description text, -- 目标描述
    f_target_metric varchar(64), -- 目标指标
    f_target_value numeric(18,4), -- 目标值
    f_current_value numeric(18,4), -- 当前值
    f_start_date date, -- 开始日期
    f_end_date date, -- 结束日期
    f_status varchar(32) DEFAULT 'active', -- 目标状态
    f_trace_id varchar(128), -- 追踪 ID
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_growth_goal IS '运营增长目标和指标目标表';
COMMENT ON COLUMN tb_growth_goal.f_id IS '主键 ID';
COMMENT ON COLUMN tb_growth_goal.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_growth_goal.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_growth_goal.f_goal_type IS '目标类型';
COMMENT ON COLUMN tb_growth_goal.f_title IS '目标标题';
COMMENT ON COLUMN tb_growth_goal.f_description IS '目标描述';
COMMENT ON COLUMN tb_growth_goal.f_target_metric IS '目标指标';
COMMENT ON COLUMN tb_growth_goal.f_target_value IS '目标值';
COMMENT ON COLUMN tb_growth_goal.f_current_value IS '当前值';
COMMENT ON COLUMN tb_growth_goal.f_start_date IS '开始日期';
COMMENT ON COLUMN tb_growth_goal.f_end_date IS '结束日期';
COMMENT ON COLUMN tb_growth_goal.f_status IS '目标状态';
COMMENT ON COLUMN tb_growth_goal.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_growth_goal.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_growth_goal.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_growth_goal.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_growth_goal.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_growth_goal.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_growth_goal.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_growth_goal.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_growth_goal.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_topic_idea (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_growth_goal_id bigint, -- 增长目标 ID
    f_source_type varchar(64), -- 来源类型
    f_source_ref_id bigint, -- 来源引用 ID
    f_topic_type varchar(64), -- 选题类型
    f_title text, -- 选题标题
    f_summary text, -- 选题摘要
    f_planned_content_type varchar(64), -- 计划内容类型
    f_command_id bigint, -- Command ID
    f_content_item_id bigint, -- 内容资产 ID
    f_status varchar(32) DEFAULT 'candidate', -- 选题状态
    f_trace_id varchar(128), -- 追踪 ID
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_topic_idea IS '选题池、热点转选题和内容计划表';
COMMENT ON COLUMN tb_topic_idea.f_id IS '主键 ID';
COMMENT ON COLUMN tb_topic_idea.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_topic_idea.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_topic_idea.f_growth_goal_id IS '增长目标 ID';
COMMENT ON COLUMN tb_topic_idea.f_source_type IS '来源类型';
COMMENT ON COLUMN tb_topic_idea.f_source_ref_id IS '来源引用 ID';
COMMENT ON COLUMN tb_topic_idea.f_topic_type IS '选题类型';
COMMENT ON COLUMN tb_topic_idea.f_title IS '选题标题';
COMMENT ON COLUMN tb_topic_idea.f_summary IS '选题摘要';
COMMENT ON COLUMN tb_topic_idea.f_planned_content_type IS '计划内容类型';
COMMENT ON COLUMN tb_topic_idea.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_topic_idea.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_topic_idea.f_status IS '选题状态';
COMMENT ON COLUMN tb_topic_idea.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_topic_idea.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_topic_idea.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_topic_idea.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_topic_idea.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_topic_idea.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_topic_idea.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_topic_idea.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_topic_idea.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_topic_score (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_topic_idea_id bigint NOT NULL, -- 选题 ID
    f_score_type varchar(64), -- 评分类型
    f_score_value numeric(18,4), -- 评分值
    f_score_json text DEFAULT '{}', -- 评分 JSON
    f_evidence_json text DEFAULT '{}', -- 证据 JSON
    f_status varchar(32) DEFAULT 'active', -- 评分状态
    f_trace_id varchar(128), -- 追踪 ID
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_topic_score IS '选题评分、证据和适配度结果表';
COMMENT ON COLUMN tb_topic_score.f_id IS '主键 ID';
COMMENT ON COLUMN tb_topic_score.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_topic_score.f_topic_idea_id IS '选题 ID';
COMMENT ON COLUMN tb_topic_score.f_score_type IS '评分类型';
COMMENT ON COLUMN tb_topic_score.f_score_value IS '评分值';
COMMENT ON COLUMN tb_topic_score.f_score_json IS '评分 JSON';
COMMENT ON COLUMN tb_topic_score.f_evidence_json IS '证据 JSON';
COMMENT ON COLUMN tb_topic_score.f_status IS '评分状态';
COMMENT ON COLUMN tb_topic_score.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_topic_score.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_topic_score.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_topic_score.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_topic_score.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_topic_score.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_topic_score.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_topic_score.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_topic_score.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_content_calendar_slot (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_growth_goal_id bigint, -- 增长目标 ID
    f_topic_idea_id bigint, -- 选题 ID
    f_content_item_id bigint, -- 内容资产 ID
    f_command_id bigint, -- Command ID
    f_slot_date date, -- 日历日期
    f_slot_time varchar(32), -- 日历时间
    f_planned_publish_time timestamp, -- 计划发布时间
    f_content_type varchar(64), -- 内容类型
    f_title text, -- 标题
    f_status varchar(32) DEFAULT 'planned', -- 日历状态
    f_trace_id varchar(128), -- 追踪 ID
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_content_calendar_slot IS '内容日历排期、计划发布时间和状态表';
COMMENT ON COLUMN tb_content_calendar_slot.f_id IS '主键 ID';
COMMENT ON COLUMN tb_content_calendar_slot.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_content_calendar_slot.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_content_calendar_slot.f_growth_goal_id IS '增长目标 ID';
COMMENT ON COLUMN tb_content_calendar_slot.f_topic_idea_id IS '选题 ID';
COMMENT ON COLUMN tb_content_calendar_slot.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_content_calendar_slot.f_command_id IS 'Command ID';
COMMENT ON COLUMN tb_content_calendar_slot.f_slot_date IS '日历日期';
COMMENT ON COLUMN tb_content_calendar_slot.f_slot_time IS '日历时间';
COMMENT ON COLUMN tb_content_calendar_slot.f_planned_publish_time IS '计划发布时间';
COMMENT ON COLUMN tb_content_calendar_slot.f_content_type IS '内容类型';
COMMENT ON COLUMN tb_content_calendar_slot.f_title IS '标题';
COMMENT ON COLUMN tb_content_calendar_slot.f_status IS '日历状态';
COMMENT ON COLUMN tb_content_calendar_slot.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_content_calendar_slot.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_content_calendar_slot.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_content_calendar_slot.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_content_calendar_slot.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_content_calendar_slot.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_content_calendar_slot.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_content_calendar_slot.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_content_calendar_slot.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_metric_source (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_content_item_id bigint, -- 内容资产 ID
    f_topic_idea_id bigint, -- 选题 ID
    f_publish_package_id bigint, -- 发布包 ID
    f_publish_attempt_id bigint, -- 发布尝试 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_source_type varchar(64), -- 指标来源类型
    f_trust_level varchar(32), -- 可信等级
    f_verification_status varchar(32), -- 校验状态
    f_metric_scope varchar(64), -- 指标范围
    f_metric_json text DEFAULT '{}', -- 指标 JSON
    f_evidence_json text DEFAULT '{}', -- 证据 JSON
    f_status varchar(32) DEFAULT 'active', -- 指标状态
    f_trace_id varchar(128), -- 追踪 ID
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_metric_source IS '账号、作品、发布包和选题的数据指标来源表';
COMMENT ON COLUMN tb_metric_source.f_id IS '主键 ID';
COMMENT ON COLUMN tb_metric_source.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_metric_source.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_metric_source.f_topic_idea_id IS '选题 ID';
COMMENT ON COLUMN tb_metric_source.f_publish_package_id IS '发布包 ID';
COMMENT ON COLUMN tb_metric_source.f_publish_attempt_id IS '发布尝试 ID';
COMMENT ON COLUMN tb_metric_source.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_metric_source.f_source_type IS '指标来源类型';
COMMENT ON COLUMN tb_metric_source.f_trust_level IS '可信等级';
COMMENT ON COLUMN tb_metric_source.f_verification_status IS '校验状态';
COMMENT ON COLUMN tb_metric_source.f_metric_scope IS '指标范围';
COMMENT ON COLUMN tb_metric_source.f_metric_json IS '指标 JSON';
COMMENT ON COLUMN tb_metric_source.f_evidence_json IS '证据 JSON';
COMMENT ON COLUMN tb_metric_source.f_status IS '指标状态';
COMMENT ON COLUMN tb_metric_source.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_metric_source.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_metric_source.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_metric_source.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_metric_source.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_metric_source.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_metric_source.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_metric_source.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_metric_source.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_attribution_link (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_content_item_id bigint, -- 内容资产 ID
    f_topic_idea_id bigint, -- 选题 ID
    f_publish_package_id bigint, -- 发布包 ID
    f_metric_source_id bigint, -- 指标来源 ID
    f_link_type varchar(64), -- 归因链接类型
    f_touchpoint_type varchar(64), -- 触点类型
    f_conversion_goal varchar(128), -- 转化目标
    f_tracking_code varchar(255), -- 追踪码
    f_target_url text, -- 目标 URL
    f_evidence_json text DEFAULT '{}', -- 证据 JSON
    f_status varchar(32) DEFAULT 'active', -- 归因状态
    f_trace_id varchar(128), -- 追踪 ID
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_attribution_link IS '内容触点、转化目标和归因链接表';
COMMENT ON COLUMN tb_attribution_link.f_id IS '主键 ID';
COMMENT ON COLUMN tb_attribution_link.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_attribution_link.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_attribution_link.f_topic_idea_id IS '选题 ID';
COMMENT ON COLUMN tb_attribution_link.f_publish_package_id IS '发布包 ID';
COMMENT ON COLUMN tb_attribution_link.f_metric_source_id IS '指标来源 ID';
COMMENT ON COLUMN tb_attribution_link.f_link_type IS '归因链接类型';
COMMENT ON COLUMN tb_attribution_link.f_touchpoint_type IS '触点类型';
COMMENT ON COLUMN tb_attribution_link.f_conversion_goal IS '转化目标';
COMMENT ON COLUMN tb_attribution_link.f_tracking_code IS '追踪码';
COMMENT ON COLUMN tb_attribution_link.f_target_url IS '目标 URL';
COMMENT ON COLUMN tb_attribution_link.f_evidence_json IS '证据 JSON';
COMMENT ON COLUMN tb_attribution_link.f_status IS '归因状态';
COMMENT ON COLUMN tb_attribution_link.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_attribution_link.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_attribution_link.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_attribution_link.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_attribution_link.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_attribution_link.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_attribution_link.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_attribution_link.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_attribution_link.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_review_insight (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_content_item_id bigint, -- 内容资产 ID
    f_topic_idea_id bigint, -- 选题 ID
    f_publish_package_id bigint, -- 发布包 ID
    f_publish_attempt_id bigint, -- 发布尝试 ID
    f_metric_source_id bigint, -- 指标来源 ID
    f_attribution_link_id bigint, -- 归因链接 ID
    f_review_type varchar(64), -- 复盘类型
    f_confidence_level varchar(32), -- 置信等级
    f_insight_text text, -- 洞察文本
    f_next_action_json text DEFAULT '{}', -- 下一步动作 JSON
    f_evidence_json text DEFAULT '{}', -- 证据 JSON
    f_status varchar(32) DEFAULT 'active', -- 洞察状态
    f_trace_id varchar(128), -- 追踪 ID
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_review_insight IS '运营复盘洞察、证据和下一步建议表';
COMMENT ON COLUMN tb_review_insight.f_id IS '主键 ID';
COMMENT ON COLUMN tb_review_insight.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_review_insight.f_content_item_id IS '内容资产 ID';
COMMENT ON COLUMN tb_review_insight.f_topic_idea_id IS '选题 ID';
COMMENT ON COLUMN tb_review_insight.f_publish_package_id IS '发布包 ID';
COMMENT ON COLUMN tb_review_insight.f_publish_attempt_id IS '发布尝试 ID';
COMMENT ON COLUMN tb_review_insight.f_metric_source_id IS '指标来源 ID';
COMMENT ON COLUMN tb_review_insight.f_attribution_link_id IS '归因链接 ID';
COMMENT ON COLUMN tb_review_insight.f_review_type IS '复盘类型';
COMMENT ON COLUMN tb_review_insight.f_confidence_level IS '置信等级';
COMMENT ON COLUMN tb_review_insight.f_insight_text IS '洞察文本';
COMMENT ON COLUMN tb_review_insight.f_next_action_json IS '下一步动作 JSON';
COMMENT ON COLUMN tb_review_insight.f_evidence_json IS '证据 JSON';
COMMENT ON COLUMN tb_review_insight.f_status IS '洞察状态';
COMMENT ON COLUMN tb_review_insight.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_review_insight.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_review_insight.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_review_insight.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_review_insight.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_review_insight.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_review_insight.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_review_insight.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_review_insight.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_operating_brief_snapshot (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_platform_account_id bigint, -- 平台账号 ID
    f_source_type varchar(64), -- 来源类型
    f_source_ref_id bigint, -- 来源引用 ID
    f_account_name varchar(255), -- 账号名称快照
    f_brief_json text DEFAULT '{}', -- 运营摘要 JSON
    f_source_hash varchar(255), -- 来源哈希
    f_snapshot_reason varchar(128), -- 快照原因
    f_status varchar(32) DEFAULT 'active', -- 快照状态
    f_trace_id varchar(128), -- 追踪 ID
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_operating_brief_snapshot IS '运营简报快照和策略上下文表';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_id IS '主键 ID';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_source_type IS '来源类型';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_source_ref_id IS '来源引用 ID';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_account_name IS '账号名称快照';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_brief_json IS '运营摘要 JSON';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_source_hash IS '来源哈希';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_snapshot_reason IS '快照原因';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_status IS '快照状态';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_trace_id IS '追踪 ID';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_operating_brief_snapshot.f_update_time IS '更新时间';


CREATE INDEX IF NOT EXISTS idx_tb_topic_idea_workspace_status ON tb_topic_idea (f_workspace_id, f_status, f_update_time DESC);

CREATE INDEX IF NOT EXISTS idx_tb_metric_source_workspace_account ON tb_metric_source (f_workspace_id, f_platform_account_id, f_status);

CREATE INDEX IF NOT EXISTS idx_tb_review_insight_workspace_status ON tb_review_insight (f_workspace_id, f_status, f_update_time DESC);

COMMIT;
