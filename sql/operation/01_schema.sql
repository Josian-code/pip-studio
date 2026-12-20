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


CREATE TABLE IF NOT EXISTS tb_operation_post (
    f_id bigint NOT NULL PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_account_id bigint NOT NULL,
    f_identity_version integer NOT NULL,
    f_platform_key varchar(64) NOT NULL,
    f_external_id varchar(200),
    f_original_url varchar(1500),
    f_url_hash varchar(64),
    f_group_id bigint NOT NULL,
    f_content_item_id bigint,
    f_view_kind varchar(16) NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_update_user_id bigint NOT NULL,
    f_version bigint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_operation_post IS '账号运营中的平台作品，仅用于复盘，不代表平台官方公开回执';
COMMENT ON COLUMN tb_operation_post.f_id IS '主键 ID';
COMMENT ON COLUMN tb_operation_post.f_workspace_id IS '所属空间';
COMMENT ON COLUMN tb_operation_post.f_account_id IS '运营账号 ID';
COMMENT ON COLUMN tb_operation_post.f_identity_version IS '账号身份版本，换目标后隔离历史';
COMMENT ON COLUMN tb_operation_post.f_platform_key IS '实际分发平台标识';
COMMENT ON COLUMN tb_operation_post.f_external_id IS '平台作品稳定标识，含子作品编号';
COMMENT ON COLUMN tb_operation_post.f_original_url IS '用户确认的原文链接，保留业务参数';
COMMENT ON COLUMN tb_operation_post.f_url_hash IS '规范化原文链接摘要';
COMMENT ON COLUMN tb_operation_post.f_group_id IS '复盘作品组，默认独立，用户明确建立同稿关联';
COMMENT ON COLUMN tb_operation_post.f_content_item_id IS '可选的站内作品 ID';
COMMENT ON COLUMN tb_operation_post.f_view_kind IS '累计消费指标口径 read 阅读、watch 观看、play 播放';
COMMENT ON COLUMN tb_operation_post.f_create_user_id IS '登记人 ID';
COMMENT ON COLUMN tb_operation_post.f_update_user_id IS '最后修改人 ID';
COMMENT ON COLUMN tb_operation_post.f_version IS '并发版本';
COMMENT ON COLUMN tb_operation_post.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_operation_post.f_update_time IS '修改时间';

CREATE UNIQUE INDEX IF NOT EXISTS uk_operation_post_external
    ON tb_operation_post (f_workspace_id, f_account_id, f_identity_version, f_external_id) WHERE f_external_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uk_operation_post_link
    ON tb_operation_post (f_workspace_id, f_account_id, f_identity_version, f_url_hash) WHERE f_url_hash IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_operation_post_group ON tb_operation_post (f_workspace_id, f_group_id);
CREATE INDEX IF NOT EXISTS idx_operation_post_content ON tb_operation_post (f_workspace_id, f_content_item_id) WHERE f_content_item_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS tb_operation_snapshot (
    f_id bigint NOT NULL PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_account_id bigint NOT NULL,
    f_identity_version integer NOT NULL,
    f_post_id bigint,
    f_metric_source_id bigint NOT NULL,
    f_observed_on date NOT NULL,
    f_published_on date,
    f_title varchar(300),
    f_views bigint,
    f_likes bigint,
    f_comments bigint,
    f_shares bigint,
    f_favorites bigint,
    f_followers bigint,
    f_revoked boolean NOT NULL DEFAULT false,
    f_create_user_id bigint NOT NULL,
    f_update_user_id bigint NOT NULL,
    f_version bigint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_operation_snapshot IS '平台作品或粉丝的日末累计观测，同日修订保留旧值，撤销整批后按有效版本回退';
COMMENT ON COLUMN tb_operation_snapshot.f_id IS '主键 ID';
COMMENT ON COLUMN tb_operation_snapshot.f_workspace_id IS '所属空间';
COMMENT ON COLUMN tb_operation_snapshot.f_account_id IS '运营账号 ID';
COMMENT ON COLUMN tb_operation_snapshot.f_identity_version IS '账号身份版本，换目标后隔离历史';
COMMENT ON COLUMN tb_operation_snapshot.f_post_id IS '平台作品 ID，空表示账号粉丝观测';
COMMENT ON COLUMN tb_operation_snapshot.f_metric_source_id IS '指标来源及录入批次 ID';
COMMENT ON COLUMN tb_operation_snapshot.f_observed_on IS '累计数据截至日，按北京时间统计';
COMMENT ON COLUMN tb_operation_snapshot.f_published_on IS '平台作品公开日，按北京时间统计';
COMMENT ON COLUMN tb_operation_snapshot.f_title IS '当次报表所载作品标题';
COMMENT ON COLUMN tb_operation_snapshot.f_views IS '累计阅读、观看或播放次数，口径见作品，空表示未知';
COMMENT ON COLUMN tb_operation_snapshot.f_likes IS '累计点赞数，空表示未知';
COMMENT ON COLUMN tb_operation_snapshot.f_comments IS '累计评论数，空表示未知';
COMMENT ON COLUMN tb_operation_snapshot.f_shares IS '累计分享数，空表示未知';
COMMENT ON COLUMN tb_operation_snapshot.f_favorites IS '累计收藏数，空表示未知';
COMMENT ON COLUMN tb_operation_snapshot.f_followers IS '累计粉丝数，空表示未知';
COMMENT ON COLUMN tb_operation_snapshot.f_revoked IS '来源批次已撤销';
COMMENT ON COLUMN tb_operation_snapshot.f_create_user_id IS '登记人 ID';
COMMENT ON COLUMN tb_operation_snapshot.f_update_user_id IS '最后修改人 ID';
COMMENT ON COLUMN tb_operation_snapshot.f_version IS '并发版本';
COMMENT ON COLUMN tb_operation_snapshot.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_operation_snapshot.f_update_time IS '修改时间';

ALTER TABLE tb_operation_snapshot
    ADD COLUMN IF NOT EXISTS f_content_type varchar(16),
    ADD COLUMN IF NOT EXISTS f_category varchar(40);
COMMENT ON COLUMN tb_operation_snapshot.f_content_type IS '本次标注的作品形式 article、image、video、audio 或 unknown，空值沿用最近标注';
COMMENT ON COLUMN tb_operation_snapshot.f_category IS '本次标注的作品主题，空值沿用最近标注，未分类表示清除标注';

CREATE INDEX IF NOT EXISTS idx_operation_snapshot_effective
    ON tb_operation_snapshot (f_workspace_id, f_post_id, f_observed_on DESC, f_id DESC)
    WHERE NOT f_revoked AND f_post_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_operation_snapshot_followers
    ON tb_operation_snapshot (f_workspace_id, f_account_id, f_identity_version, f_observed_on DESC, f_id DESC)
    WHERE NOT f_revoked AND f_post_id IS NULL;
CREATE INDEX IF NOT EXISTS idx_operation_snapshot_batch ON tb_operation_snapshot (f_workspace_id, f_metric_source_id);

ALTER TABLE tb_review_insight ADD COLUMN IF NOT EXISTS f_operation_group_id bigint;
COMMENT ON COLUMN tb_review_insight.f_operation_group_id IS '运营作品组 ID，复盘由服务端校验可见性后绑定';
CREATE INDEX IF NOT EXISTS idx_review_operation_group
    ON tb_review_insight (f_workspace_id, f_operation_group_id, f_id DESC) WHERE f_operation_group_id IS NOT NULL AND f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_metric_operation_batch
    ON tb_metric_source (f_workspace_id, f_id DESC) WHERE f_metric_scope = 'analyticsBatch' AND f_deleted = 0;

COMMIT;
