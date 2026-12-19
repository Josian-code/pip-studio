-- Pip Studio inspiration schema.
-- Module: 灵感、热榜和热点订阅模块
-- Boundary: platform/channel catalog, channel facts, hotspot normalization,
-- collection records, observations, industry classification, config profiles and user follows.

-- 标题和摘要的长关键词模糊搜索使用 PostgreSQL pg_trgm；短关键词由查询层回退普通 ILIKE。
CREATE EXTENSION IF NOT EXISTS pg_trgm;

BEGIN;

-- The project has not been released. Remove the old hotspot and temporary subscription model.
DROP TABLE IF EXISTS tb_hotspot_observation CASCADE;
DROP TABLE IF EXISTS tb_hotspot_item_industry CASCADE;
DROP TABLE IF EXISTS tb_hotspot_industry CASCADE;
DROP TABLE IF EXISTS tb_hotspot_channel_item CASCADE;
DROP TABLE IF EXISTS tb_hotspot_collect_record CASCADE;
DROP TABLE IF EXISTS tb_hotspot_channel CASCADE;
DROP TABLE IF EXISTS tb_hotspot_platform CASCADE;
DROP TABLE IF EXISTS tb_inspiration_source_follow CASCADE;
DROP TABLE IF EXISTS tb_inspiration_user_source_state CASCADE;
DROP TABLE IF EXISTS tb_inspiration_content_item CASCADE;
DROP TABLE IF EXISTS tb_inspiration_ingest_record CASCADE;

DROP VIEW IF EXISTS v_inspiration_discovery_channel_topic;
DROP VIEW IF EXISTS v_inspiration_discovery_topic;
DROP TABLE IF EXISTS tb_inspiration_platform;
CREATE TABLE tb_inspiration_platform (
    f_id bigint PRIMARY KEY,
    f_platform_key varchar(128) NOT NULL,
    f_platform_name varchar(255) NOT NULL,
    f_platform_type varchar(32) NOT NULL DEFAULT 'other',
    f_access_region varchar(16) NOT NULL DEFAULT 'domestic',
    f_nsfw boolean NOT NULL DEFAULT false,
    f_home_url text,
    f_logo_source_url text,
    f_logo_storage_key text,
    f_alias_json jsonb NOT NULL DEFAULT '[]'::jsonb,
    f_catalog_visible boolean NOT NULL DEFAULT true,
    f_heat_weight numeric(8, 4) NOT NULL DEFAULT 1.0000,
    f_sort_weight integer NOT NULL DEFAULT 0,
    f_meta_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_operator_user_id bigint,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted integer NOT NULL DEFAULT 0,
    f_create_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE tb_inspiration_platform IS '灵感平台主数据表，保存热榜平台、订阅站点和内容机构';
COMMENT ON COLUMN tb_inspiration_platform.f_platform_key IS '平台稳定唯一 key';
COMMENT ON COLUMN tb_inspiration_platform.f_platform_name IS '平台展示名称';
COMMENT ON COLUMN tb_inspiration_platform.f_platform_type IS '平台类型：social、media、search、community、blog、organization、other';
COMMENT ON COLUMN tb_inspiration_platform.f_access_region IS '平台归属：domestic=国内平台，foreign=国外平台';
COMMENT ON COLUMN tb_inspiration_platform.f_nsfw IS '是否为 NSFW 平台；用于内容访问安全策略标记';
COMMENT ON COLUMN tb_inspiration_platform.f_home_url IS '平台主页地址';
COMMENT ON COLUMN tb_inspiration_platform.f_logo_source_url IS '平台 logo 展示地址，保存随系统发布的本地静态资源相对路径';
COMMENT ON COLUMN tb_inspiration_platform.f_logo_storage_key IS '已归档 logo 的对象存储 key';
COMMENT ON COLUMN tb_inspiration_platform.f_alias_json IS '平台别名、旧名、英文名和参考项目名称数组';
COMMENT ON COLUMN tb_inspiration_platform.f_catalog_visible IS '平台是否在前台热榜和订阅平台目录中可见；仅控制入口，不改变渠道采集状态';
COMMENT ON COLUMN tb_inspiration_platform.f_heat_weight IS '平台热度权重，仅参与热度算法；默认 1，不得复用展示排序权重';
COMMENT ON COLUMN tb_inspiration_platform.f_sort_weight IS '平台展示排序权重';
COMMENT ON COLUMN tb_inspiration_platform.f_meta_json IS '机构类型和参考项目等低频扩展信息';
COMMENT ON COLUMN tb_inspiration_platform.f_operator_user_id IS '最近操作用户 ID';

CREATE UNIQUE INDEX ux_tb_inspiration_platform_key
    ON tb_inspiration_platform (f_platform_key)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_platform_catalog_sort
    ON tb_inspiration_platform (f_catalog_visible, f_sort_weight, f_platform_key)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_platform_access_policy
    ON tb_inspiration_platform (f_access_region, f_nsfw, f_catalog_visible)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_platform_alias
    ON tb_inspiration_platform USING gin (f_alias_json)
    WHERE f_deleted = 0;

DROP TABLE IF EXISTS tb_inspiration_channel;
CREATE TABLE tb_inspiration_channel (
    f_id bigint PRIMARY KEY,
    f_source_scope varchar(16) NOT NULL,
    f_workspace_id bigint,
    f_creator_user_id bigint,
    f_platform_id bigint,
    f_channel_key varchar(128) NOT NULL,
    f_channel_name varchar(255) NOT NULL,
    f_channel_description text NOT NULL DEFAULT '',
    f_icon_source_url text,
    f_icon_storage_key text,
    f_source_kind varchar(32) NOT NULL DEFAULT 'rss',
    f_hotlist_enabled boolean NOT NULL DEFAULT false,
    f_subscription_enabled boolean NOT NULL DEFAULT false,
    f_recommended_inspiration_type varchar(32) NOT NULL DEFAULT 'article',
    f_entry_type varchar(32) NOT NULL DEFAULT 'executable_channel',
    f_is_primary_hotlist boolean NOT NULL DEFAULT false,
    f_template_channel_id bigint,
    f_template_version varchar(32) NOT NULL DEFAULT 'none',
    f_instance_parameter_hash varchar(64),
    f_region_override varchar(32),
    f_language_override varchar(32),
    f_timezone_override varchar(64),
    f_hotlist_catalog_visible boolean NOT NULL DEFAULT false,
    f_subscription_catalog_visible boolean NOT NULL DEFAULT false,
    f_followable boolean NOT NULL DEFAULT false,
    f_collect_policy varchar(32) NOT NULL DEFAULT 'manual',
    f_collect_mode varchar(32) NOT NULL,
    f_adapter_code varchar(128) NOT NULL,
    f_auth_mode varchar(32) NOT NULL DEFAULT 'none',
    f_source_url text,
    f_source_url_hash varchar(64),
    f_home_url text,
    f_template_schema_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_config_schema_version varchar(64) NOT NULL DEFAULT 'inspiration-channel-v1',
    f_config_status varchar(32) NOT NULL DEFAULT 'incomplete',
    f_config_hash varchar(64) NOT NULL,
    f_config_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_credential_profile_key varchar(128) NOT NULL DEFAULT 'none',
    f_fetch_checkpoint_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_refresh_interval_seconds integer NOT NULL DEFAULT 1800,
    f_priority integer NOT NULL DEFAULT 100,
    f_lifecycle_status varchar(32) NOT NULL DEFAULT 'candidate',
    f_compliance_status varchar(32) NOT NULL DEFAULT 'review',
    f_compliance_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_last_collect_record_id bigint,
    f_last_snapshot_collect_record_id bigint,
    f_next_collect_time timestamp without time zone NOT NULL
        DEFAULT (CURRENT_TIMESTAMP AT TIME ZONE 'UTC'),
    f_manual_required boolean NOT NULL DEFAULT false,
    f_manual_required_reason varchar(255) NOT NULL DEFAULT 'none',
    f_manual_required_time timestamp without time zone,
    f_recovery_status varchar(32) NOT NULL DEFAULT 'healthy',
    f_recovery_incident_id varchar(64),
    f_recovery_started_time timestamp without time zone,
    f_recovery_failure_count integer NOT NULL DEFAULT 0,
    f_recovery_repair_job_id bigint,
    f_recovery_repair_config_hash varchar(128),
    f_heat_weight numeric(8, 4) NOT NULL DEFAULT 1.0000,
    f_sort_weight integer NOT NULL DEFAULT 0,
    f_meta_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_operator_user_id bigint,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted integer NOT NULL DEFAULT 0,
    f_create_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE tb_inspiration_channel IS '统一灵感渠道表，保存热榜渠道、系统 RSS、用户自定义 RSS 和参数模板';
COMMENT ON COLUMN tb_inspiration_channel.f_source_scope IS '来源归属：system 或 workspace';
COMMENT ON COLUMN tb_inspiration_channel.f_workspace_id IS 'Workspace 自定义渠道所属 Workspace ID';
COMMENT ON COLUMN tb_inspiration_channel.f_creator_user_id IS 'Workspace 自定义渠道创建用户 ID';
COMMENT ON COLUMN tb_inspiration_channel.f_platform_id IS '唯一所属平台 ID；系统热榜和系统订阅渠道必填，自定义且无法匹配平台时允许为空';
COMMENT ON COLUMN tb_inspiration_channel.f_channel_key IS '渠道稳定 key';
COMMENT ON COLUMN tb_inspiration_channel.f_channel_name IS '渠道展示名称';
COMMENT ON COLUMN tb_inspiration_channel.f_channel_description IS '渠道简介、订阅发现说明或模板说明';
COMMENT ON COLUMN tb_inspiration_channel.f_icon_source_url IS '渠道或 Feed 图标原始地址';
COMMENT ON COLUMN tb_inspiration_channel.f_icon_storage_key IS '已归档渠道图标对象存储 key';
COMMENT ON COLUMN tb_inspiration_channel.f_source_kind IS '渠道来源类型，固定为 rss';
COMMENT ON COLUMN tb_inspiration_channel.f_hotlist_enabled IS '是否用于热榜发现';
COMMENT ON COLUMN tb_inspiration_channel.f_subscription_enabled IS '是否进入订阅链路，仅支持 RSS 渠道';
COMMENT ON COLUMN tb_inspiration_channel.f_recommended_inspiration_type IS '频道推荐灵感类型：article、social、image、video、audio；仅用于系统目录分类和订阅默认值，用户最终选择保存在关注表';
COMMENT ON COLUMN tb_inspiration_channel.f_entry_type IS '目录类型：executable_channel、route_template、account_template';
COMMENT ON COLUMN tb_inspiration_channel.f_is_primary_hotlist IS '是否为平台主榜，每个平台最多一个';
COMMENT ON COLUMN tb_inspiration_channel.f_template_channel_id IS '参数实例来源模板渠道 ID';
COMMENT ON COLUMN tb_inspiration_channel.f_template_version IS '模板版本，普通频道使用 none';
COMMENT ON COLUMN tb_inspiration_channel.f_instance_parameter_hash IS '模板实例参数身份 SHA-256';
COMMENT ON COLUMN tb_inspiration_channel.f_region_override IS '渠道区域标记；按渠道自身来源填写，不依赖平台默认值';
COMMENT ON COLUMN tb_inspiration_channel.f_language_override IS '渠道语言标记；按渠道自身内容填写，不依赖平台默认值';
COMMENT ON COLUMN tb_inspiration_channel.f_timezone_override IS '渠道 IANA 时区标记；按渠道自身时间语义填写，不依赖平台默认值';
COMMENT ON COLUMN tb_inspiration_channel.f_hotlist_catalog_visible IS '是否在热榜平台和热榜渠道目录中可见；与热榜能力、采集状态分离';
COMMENT ON COLUMN tb_inspiration_channel.f_subscription_catalog_visible IS '是否在订阅目录和订阅发现页可见';
COMMENT ON COLUMN tb_inspiration_channel.f_followable IS '是否允许用户关注或订阅';
COMMENT ON COLUMN tb_inspiration_channel.f_collect_policy IS '采集策略：always、on_follow、manual';
COMMENT ON COLUMN tb_inspiration_channel.f_collect_mode IS '采集模式：rss';
COMMENT ON COLUMN tb_inspiration_channel.f_adapter_code IS 'RSS 采集适配器，固定为 generic_rss';
COMMENT ON COLUMN tb_inspiration_channel.f_auth_mode IS '认证模式：none、api_key、bearer_token、basic、cookie、preflight_cookie、manual_cookie、oauth2、custom';
COMMENT ON COLUMN tb_inspiration_channel.f_source_url IS '最终规范采集地址';
COMMENT ON COLUMN tb_inspiration_channel.f_source_url_hash IS '规范来源地址的 SHA-256 值';
COMMENT ON COLUMN tb_inspiration_channel.f_home_url IS '用户打开的渠道主页';
COMMENT ON COLUMN tb_inspiration_channel.f_template_schema_json IS '参数模板 JSON schema';
COMMENT ON COLUMN tb_inspiration_channel.f_config_schema_version IS '采集配置结构版本';
COMMENT ON COLUMN tb_inspiration_channel.f_config_status IS '配置状态：ready、incomplete、invalid';
COMMENT ON COLUMN tb_inspiration_channel.f_config_hash IS '影响采集结果的规范配置 SHA-256';
COMMENT ON COLUMN tb_inspiration_channel.f_config_json IS 'RSSHub 路由或 X 专用采集配置';
COMMENT ON COLUMN tb_inspiration_channel.f_credential_profile_key IS '凭据引用 key，不保存明文凭据';
COMMENT ON COLUMN tb_inspiration_channel.f_fetch_checkpoint_json IS 'ETag、Last-Modified、cursor 和 commit SHA 等增量游标';
COMMENT ON COLUMN tb_inspiration_channel.f_refresh_interval_seconds IS '渠道采集间隔秒';
COMMENT ON COLUMN tb_inspiration_channel.f_priority IS '调度优先级，值越小优先级越高';
COMMENT ON COLUMN tb_inspiration_channel.f_lifecycle_status IS '生命周期状态：candidate、active、paused、restricted、disabled';
COMMENT ON COLUMN tb_inspiration_channel.f_compliance_status IS '合规状态：allowed、review、restricted、blocked';
COMMENT ON COLUMN tb_inspiration_channel.f_compliance_json IS '渠道合规摘要';
COMMENT ON COLUMN tb_inspiration_channel.f_last_collect_record_id IS '最近一次采集尝试记录 ID';
COMMENT ON COLUMN tb_inspiration_channel.f_last_snapshot_collect_record_id IS '最近一次可作为前台完整快照的采集记录 ID，成功空结果也允许推进';
COMMENT ON COLUMN tb_inspiration_channel.f_next_collect_time IS '下次允许调度的 UTC 时间，失败退避直接推进该字段';
COMMENT ON COLUMN tb_inspiration_channel.f_manual_required IS '是否需要人工介入';
COMMENT ON COLUMN tb_inspiration_channel.f_manual_required_reason IS '人工介入原因代码';
COMMENT ON COLUMN tb_inspiration_channel.f_manual_required_time IS '进入人工介入状态的时间，未进入时为空';
COMMENT ON COLUMN tb_inspiration_channel.f_recovery_status IS '故障恢复阶段：healthy/self_healing/pending_operator/pending_it/observing；repairing 由关联活跃 Job 派生';
COMMENT ON COLUMN tb_inspiration_channel.f_recovery_incident_id IS '当前或最近一轮故障编号，观察通过前不重置';
COMMENT ON COLUMN tb_inspiration_channel.f_recovery_started_time IS '本轮首次失败 UTC 时间';
COMMENT ON COLUMN tb_inspiration_channel.f_recovery_failure_count IS '本轮实际采集失败次数，含首次失败和观察期复发';
COMMENT ON COLUMN tb_inspiration_channel.f_recovery_repair_job_id IS '最近一次受控修复 Job ID，不设物理外键';
COMMENT ON COLUMN tb_inspiration_channel.f_recovery_repair_config_hash IS '最近修复配置指纹，防止同一故障无限重复修复';
CREATE INDEX idx_tb_inspiration_channel_recovery
    ON tb_inspiration_channel (f_recovery_status, f_recovery_started_time, f_id)
    WHERE f_deleted = 0;
COMMENT ON COLUMN tb_inspiration_channel.f_heat_weight IS '渠道热度权重，承载榜单类型和渠道质量差异；默认 1，不得复用目录排序权重';
COMMENT ON COLUMN tb_inspiration_channel.f_sort_weight IS '目录展示排序';
COMMENT ON COLUMN tb_inspiration_channel.f_meta_json IS '参考项目、机构标签、customRss等低频扩展信息';
COMMENT ON COLUMN tb_inspiration_channel.f_operator_user_id IS '最近操作用户 ID';

CREATE UNIQUE INDEX ux_tb_inspiration_channel_system_key
    ON tb_inspiration_channel (f_channel_key)
    WHERE f_source_scope = 'system' AND f_deleted = 0;
CREATE UNIQUE INDEX ux_tb_inspiration_channel_workspace_key
    ON tb_inspiration_channel (f_workspace_id, f_channel_key)
    WHERE f_source_scope = 'workspace' AND f_workspace_id IS NOT NULL AND f_deleted = 0;
CREATE UNIQUE INDEX ux_tb_inspiration_channel_workspace_url
    ON tb_inspiration_channel (f_workspace_id, f_source_url_hash)
    WHERE f_source_scope = 'workspace' AND f_source_url_hash IS NOT NULL AND f_deleted = 0;
CREATE UNIQUE INDEX ux_tb_inspiration_channel_system_subscription_url
    ON tb_inspiration_channel (f_source_url_hash)
    WHERE f_source_scope = 'system'
      AND f_source_kind = 'rss'
      AND f_subscription_enabled = true
      AND f_entry_type = 'executable_channel'
      AND f_source_url_hash IS NOT NULL
      AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_subscription_catalog
    ON tb_inspiration_channel (
        f_recommended_inspiration_type,
        f_platform_id,
        f_subscription_catalog_visible,
        f_sort_weight,
        f_channel_key,
        f_id
    )
    WHERE f_source_kind = 'rss'
      AND f_subscription_enabled = true
      AND f_deleted = 0;
CREATE UNIQUE INDEX ux_tb_inspiration_channel_primary_hotlist
    ON tb_inspiration_channel (f_platform_id)
    WHERE f_is_primary_hotlist = true
      AND f_hotlist_enabled = true
      AND f_deleted = 0;
CREATE UNIQUE INDEX ux_tb_inspiration_channel_template_instance
    ON tb_inspiration_channel (
        f_template_channel_id,
        f_template_version,
        f_instance_parameter_hash
    )
    WHERE f_template_channel_id IS NOT NULL
      AND f_instance_parameter_hash IS NOT NULL
      AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_schedule
    ON tb_inspiration_channel (
        f_lifecycle_status,
        f_manual_required,
        f_next_collect_time,
        f_priority,
        f_id
    )
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_due_claim
    ON tb_inspiration_channel (
        f_priority,
        f_next_collect_time,
        f_sort_weight,
        f_channel_key,
        f_id
    )
    WHERE f_lifecycle_status = 'active'
      AND f_entry_type = 'executable_channel'
      AND f_config_status = 'ready'
      AND f_compliance_status = 'allowed'
      AND f_collect_policy != 'manual'
      AND f_manual_required = false
      AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_capability
    ON tb_inspiration_channel (
        f_hotlist_enabled,
        f_subscription_enabled,
        f_lifecycle_status,
        f_sort_weight,
        f_id
    )
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_catalog
    ON tb_inspiration_channel (
        f_platform_id,
        f_hotlist_enabled,
        f_subscription_enabled,
        f_entry_type,
        f_hotlist_catalog_visible,
        f_subscription_catalog_visible,
        f_followable,
        f_lifecycle_status,
        f_sort_weight,
        f_id
    )
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_platform
    ON tb_inspiration_channel (
        f_platform_id,
        f_hotlist_enabled,
        f_lifecycle_status,
        f_sort_weight
    )
    WHERE f_platform_id IS NOT NULL AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_last_collect
    ON tb_inspiration_channel (f_last_collect_record_id)
    WHERE f_last_collect_record_id IS NOT NULL AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_last_snapshot
    ON tb_inspiration_channel (f_last_snapshot_collect_record_id)
    WHERE f_last_snapshot_collect_record_id IS NOT NULL AND f_deleted = 0;

DROP TABLE IF EXISTS tb_inspiration_websub_subscription;
CREATE TABLE tb_inspiration_websub_subscription (
    f_id bigint PRIMARY KEY,
    f_channel_id bigint NOT NULL,
    f_hub_url text NOT NULL,
    f_hub_url_hash varchar(64) NOT NULL,
    f_topic_url text NOT NULL,
    f_topic_url_hash varchar(64) NOT NULL,
    f_callback_key varchar(64) NOT NULL,
    f_secret_ref varchar(255) NOT NULL DEFAULT 'none',
    f_status varchar(32) NOT NULL DEFAULT 'discovered',
    f_verification_status varchar(32) NOT NULL DEFAULT 'unverified',
    f_lease_seconds integer NOT NULL DEFAULT 0,
    f_lease_expires_at timestamp without time zone,
    f_renew_at timestamp without time zone,
    f_next_action_time timestamp without time zone NOT NULL
        DEFAULT (CURRENT_TIMESTAMP AT TIME ZONE 'UTC'),
    f_last_request_time timestamp without time zone,
    f_last_verification_time timestamp without time zone,
    f_last_callback_time timestamp without time zone,
    f_last_success_time timestamp without time zone,
    f_failure_count integer NOT NULL DEFAULT 0,
    f_last_error_code varchar(128) NOT NULL DEFAULT 'none',
    f_last_error_message varchar(1024) NOT NULL DEFAULT '',
    f_diagnostic_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted integer NOT NULL DEFAULT 0,
    f_create_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE tb_inspiration_websub_subscription IS 'WebSub 技术状态表，保存渠道对应 hub/topic 的验证、租约和续期状态，不承载业务内容事实';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_channel_id IS '关联的统一灵感渠道 ID';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_hub_url IS 'WebSub hub 规范地址';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_hub_url_hash IS 'WebSub hub 规范地址 SHA-256';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_topic_url IS 'WebSub topic/self 规范地址';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_topic_url_hash IS 'WebSub topic/self 规范地址 SHA-256';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_callback_key IS '不可预测的公开回调查询 key';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_secret_ref IS '回调签名密钥引用，只保存派生密钥版本和引用，不保存明文密钥';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_status IS '生命周期状态：discovered、subscribing、subscribed、unsubscribing、unsubscribed、failed';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_verification_status IS '验证状态：unverified、pending、verified、denied、failed';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_lease_seconds IS 'hub 最后确认的租约秒数';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_lease_expires_at IS '当前租约 UTC 到期时间';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_renew_at IS '计划发起续期的 UTC 时间';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_next_action_time IS '多实例可领取的下一次协议动作 UTC 时间';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_last_request_time IS '最近一次 subscribe 或 unsubscribe 请求时间';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_last_verification_time IS '最近一次 hub 验证回调时间';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_last_callback_time IS '最近一次通过安全校验的内容通知时间';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_last_success_time IS '最近一次成功完成订阅、续期、取消或通知入队时间';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_failure_count IS '连续协议失败次数';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_last_error_code IS '最近协议错误代码，无错误使用 none';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_last_error_message IS '最近协议错误摘要，不保存密钥和原始回调正文';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_diagnostic_json IS 'WebSub 协议诊断、状态来源和最近动作摘要';

CREATE UNIQUE INDEX ux_tb_inspiration_websub_callback_key
    ON tb_inspiration_websub_subscription (f_callback_key)
    WHERE f_deleted = 0;
CREATE UNIQUE INDEX ux_tb_inspiration_websub_effective_subscription
    ON tb_inspiration_websub_subscription (
        f_channel_id,
        f_hub_url_hash,
        f_topic_url_hash
    )
    WHERE f_status <> 'unsubscribed' AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_websub_due_action
    ON tb_inspiration_websub_subscription (f_next_action_time, f_id)
    WHERE f_status IN ('discovered', 'subscribing', 'subscribed', 'unsubscribing', 'failed')
      AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_websub_lease
    ON tb_inspiration_websub_subscription (f_renew_at, f_lease_expires_at, f_id)
    WHERE f_status = 'subscribed' AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_websub_channel
    ON tb_inspiration_websub_subscription (f_channel_id, f_status, f_id)
    WHERE f_deleted = 0;

DROP TABLE IF EXISTS tb_inspiration_channel_item;
CREATE TABLE tb_inspiration_channel_item (
    f_id bigint PRIMARY KEY,
    f_channel_id bigint NOT NULL,
    f_workspace_id bigint,
    f_channel_item_key varchar(255) NOT NULL,
    f_external_id varchar(255),
    f_title_fingerprint varchar(64) NOT NULL,
    f_content_fingerprint varchar(64) NOT NULL,
    f_title varchar(512) NOT NULL,
    f_summary text NOT NULL DEFAULT '',
    f_content_format varchar(32) NOT NULL DEFAULT 'none',
    f_content_body text NOT NULL DEFAULT '',
    f_content_storage_key text,
    f_content_size_bytes bigint NOT NULL DEFAULT 0,
    f_author varchar(255) NOT NULL DEFAULT 'unknown',
    f_content_language varchar(32) NOT NULL DEFAULT 'und',
    f_source_url text,
    f_canonical_url text,
    f_canonical_url_hash varchar(64),
    f_cover_source_url text,
    f_cover_storage_key text,
    f_media_schema_version varchar(64) NOT NULL DEFAULT 'inspiration-media-v2',
    f_media_json jsonb NOT NULL DEFAULT '[]'::jsonb,
    f_primary_media_hash varchar(64),
    f_published_time timestamp without time zone NOT NULL,
    f_source_updated_time timestamp without time zone,
    f_published_time_reliable boolean NOT NULL DEFAULT false,
    f_feed_time timestamp without time zone NOT NULL,
    f_current_rank_no integer NOT NULL DEFAULT 0,
    f_heat_available boolean NOT NULL DEFAULT false,
    f_current_raw_heat_text varchar(128) NOT NULL DEFAULT 'unavailable',
    f_current_raw_heat_value numeric(20, 4) NOT NULL DEFAULT 0,
    f_heat_score numeric(20, 4) NOT NULL DEFAULT 0,
    f_metric_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_compliance_status varchar(32) NOT NULL DEFAULT 'review',
    f_compliance_reason varchar(512) NOT NULL DEFAULT 'none',
    f_rights_status varchar(32) NOT NULL DEFAULT 'unknown',
    f_license_code varchar(128) NOT NULL DEFAULT 'unknown',
    f_attribution_text text NOT NULL DEFAULT '',
    f_first_seen_time timestamp without time zone NOT NULL,
    f_last_seen_time timestamp without time zone NOT NULL,
    f_content_changed_time timestamp without time zone NOT NULL,
    f_presence_status varchar(32) NOT NULL DEFAULT 'active',
    f_expire_time timestamp without time zone NOT NULL,
    f_meta_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted integer NOT NULL DEFAULT 0,
    f_create_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE tb_inspiration_channel_item IS '渠道内容事实表，保存热榜、订阅和导入渠道内去重后的当前事实';
COMMENT ON COLUMN tb_inspiration_channel_item.f_channel_id IS '所属渠道 ID';
COMMENT ON COLUMN tb_inspiration_channel_item.f_workspace_id IS 'Workspace 私有渠道事实所属 Workspace ID，系统渠道事实为空';
COMMENT ON COLUMN tb_inspiration_channel_item.f_channel_item_key IS '渠道内稳定条目 key';
COMMENT ON COLUMN tb_inspiration_channel_item.f_external_id IS '来源真实稳定条目 ID';
COMMENT ON COLUMN tb_inspiration_channel_item.f_title_fingerprint IS '规范标题 SHA-256';
COMMENT ON COLUMN tb_inspiration_channel_item.f_content_fingerprint IS '规范内容事实 SHA-256';
COMMENT ON COLUMN tb_inspiration_channel_item.f_title IS '来源标题';
COMMENT ON COLUMN tb_inspiration_channel_item.f_summary IS '来源摘要';
COMMENT ON COLUMN tb_inspiration_channel_item.f_content_format IS '正文格式：none、text、html、markdown';
COMMENT ON COLUMN tb_inspiration_channel_item.f_content_body IS '清洗后的 RSS 全文、社交正文或导入内容';
COMMENT ON COLUMN tb_inspiration_channel_item.f_content_storage_key IS '大正文对象存储 key，与 content_body 二选一';
COMMENT ON COLUMN tb_inspiration_channel_item.f_content_size_bytes IS '清洗后正文实际字节数';
COMMENT ON COLUMN tb_inspiration_channel_item.f_author IS '作者或发布主体';
COMMENT ON COLUMN tb_inspiration_channel_item.f_content_language IS '条目实际内容语言';
COMMENT ON COLUMN tb_inspiration_channel_item.f_source_url IS '来源返回的原始条目 URL';
COMMENT ON COLUMN tb_inspiration_channel_item.f_canonical_url IS '规范化稳定内容 URL';
COMMENT ON COLUMN tb_inspiration_channel_item.f_canonical_url_hash IS '规范 URL SHA-256';
COMMENT ON COLUMN tb_inspiration_channel_item.f_cover_source_url IS '来源封面 URL';
COMMENT ON COLUMN tb_inspiration_channel_item.f_cover_storage_key IS '已归档封面对象存储 key';
COMMENT ON COLUMN tb_inspiration_channel_item.f_media_schema_version IS '媒体 JSON 结构版本，当前统一为 inspiration-media-v2';
COMMENT ON COLUMN tb_inspiration_channel_item.f_media_json IS 'inspiration-media-v2 envelope，保存图片、视频、音频和附件的稳定来源事实';
COMMENT ON COLUMN tb_inspiration_channel_item.f_primary_media_hash IS '主媒体内容或稳定媒体地址摘要';
COMMENT ON COLUMN tb_inspiration_channel_item.f_published_time IS '来源发布时间，缺失时使用首次发现时间并标记不可靠';
COMMENT ON COLUMN tb_inspiration_channel_item.f_source_updated_time IS '来源明确提供的最近更新时间，未提供时为空';
COMMENT ON COLUMN tb_inspiration_channel_item.f_published_time_reliable IS '发布时间是否由来源可靠提供';
COMMENT ON COLUMN tb_inspiration_channel_item.f_feed_time IS '订阅稳定分页时间，创建后不得修改';
COMMENT ON COLUMN tb_inspiration_channel_item.f_current_rank_no IS '当前渠道内排名';
COMMENT ON COLUMN tb_inspiration_channel_item.f_heat_available IS '来源是否提供可计算热度';
COMMENT ON COLUMN tb_inspiration_channel_item.f_current_raw_heat_text IS '当前原始热度文本';
COMMENT ON COLUMN tb_inspiration_channel_item.f_current_raw_heat_value IS '当前原始热度数值';
COMMENT ON COLUMN tb_inspiration_channel_item.f_heat_score IS '当前来源热度分，范围 0-80；按固定名次曲线和平台、渠道权重计算，在榜期间不做时间衰减';
COMMENT ON COLUMN tb_inspiration_channel_item.f_metric_json IS '当前点赞、评论、转发等来源指标';
COMMENT ON COLUMN tb_inspiration_channel_item.f_compliance_status IS '内容合规状态';
COMMENT ON COLUMN tb_inspiration_channel_item.f_compliance_reason IS '内容合规原因';
COMMENT ON COLUMN tb_inspiration_channel_item.f_rights_status IS '内容权利状态';
COMMENT ON COLUMN tb_inspiration_channel_item.f_license_code IS '来源许可证代码';
COMMENT ON COLUMN tb_inspiration_channel_item.f_attribution_text IS '内容来源署名';
COMMENT ON COLUMN tb_inspiration_channel_item.f_first_seen_time IS '首次采集时间';
COMMENT ON COLUMN tb_inspiration_channel_item.f_last_seen_time IS '最近采集时间';
COMMENT ON COLUMN tb_inspiration_channel_item.f_content_changed_time IS '规范内容事实最近一次真实变化时间，重复命中但内容未变时不推进';
COMMENT ON COLUMN tb_inspiration_channel_item.f_presence_status IS '存在状态：active、off_board、stale、expired、suppressed、deleted、retracted';
COMMENT ON COLUMN tb_inspiration_channel_item.f_expire_time IS '统一 7 天滚动保留的过期时间';
COMMENT ON COLUMN tb_inspiration_channel_item.f_meta_json IS '低频扩展信息';

CREATE UNIQUE INDEX ux_tb_inspiration_channel_item_key
    ON tb_inspiration_channel_item (f_channel_id, f_channel_item_key)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_item_feed
    ON tb_inspiration_channel_item (f_channel_id, f_feed_time DESC, f_id DESC)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_item_workspace_feed
    ON tb_inspiration_channel_item (f_workspace_id, f_channel_id, f_feed_time DESC, f_id DESC)
    WHERE f_workspace_id IS NOT NULL AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_item_presence
    ON tb_inspiration_channel_item (f_channel_id, f_presence_status, f_last_seen_time DESC, f_id DESC)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_item_published
    ON tb_inspiration_channel_item (f_channel_id, f_published_time DESC, f_last_seen_time DESC, f_id DESC)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_item_search
    ON tb_inspiration_channel_item USING gin (
        (
            COALESCE(f_title, '')
            || ' '
            || COALESCE(f_summary, '')
        ) gin_trgm_ops
    )
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_item_canonical
    ON tb_inspiration_channel_item (f_canonical_url_hash)
    WHERE f_canonical_url_hash IS NOT NULL AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_item_fingerprint
    ON tb_inspiration_channel_item (f_content_fingerprint)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_item_media
    ON tb_inspiration_channel_item (f_primary_media_hash)
    WHERE f_primary_media_hash IS NOT NULL AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_item_rank
    ON tb_inspiration_channel_item (f_channel_id, f_current_rank_no, f_id)
    WHERE f_current_rank_no > 0 AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_item_heat
    ON tb_inspiration_channel_item (f_channel_id, f_heat_score DESC, f_id)
    WHERE f_heat_available = true AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_channel_item_expire
    ON tb_inspiration_channel_item (f_expire_time, f_id)
    WHERE f_deleted = 0;

DROP TABLE IF EXISTS tb_hotspot_item;
CREATE TABLE tb_hotspot_item (
    f_id bigint PRIMARY KEY,
    f_hotspot_key varchar(128) NOT NULL,
    f_item_fingerprint varchar(64) NOT NULL,
    f_title_fingerprint varchar(64) NOT NULL,
    f_title varchar(512) NOT NULL,
    f_summary text NOT NULL DEFAULT '',
    f_primary_channel_item_id bigint NOT NULL,
    f_source_channel_item_ids_json jsonb NOT NULL,
    f_heat_score numeric(20, 4) NOT NULL DEFAULT 0,
    f_heat_change numeric(20, 4) NOT NULL DEFAULT 0,
    f_heat_score_time timestamp without time zone NOT NULL,
    f_channel_coverage_count integer NOT NULL DEFAULT 1,
    f_platform_coverage_count integer NOT NULL DEFAULT 1,
    f_trend_status varchar(32) NOT NULL DEFAULT 'new',
    f_first_seen_time timestamp without time zone NOT NULL,
    f_last_seen_time timestamp without time zone NOT NULL,
    f_display_status varchar(32) NOT NULL DEFAULT 'active',
    f_suppression_reason varchar(255) NOT NULL DEFAULT 'none',
    f_merge_evidence_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted integer NOT NULL DEFAULT 0,
    f_create_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE tb_hotspot_item IS '跨渠道归一化热点当前事实表，仅保存热榜内容';
COMMENT ON COLUMN tb_hotspot_item.f_hotspot_key IS '归一化热点稳定 key';
COMMENT ON COLUMN tb_hotspot_item.f_item_fingerprint IS '跨渠道去重指纹';
COMMENT ON COLUMN tb_hotspot_item.f_title_fingerprint IS '归一化标题指纹';
COMMENT ON COLUMN tb_hotspot_item.f_title IS '归一化展示标题';
COMMENT ON COLUMN tb_hotspot_item.f_summary IS '归一化展示摘要';
COMMENT ON COLUMN tb_hotspot_item.f_primary_channel_item_id IS '主渠道事实 ID';
COMMENT ON COLUMN tb_hotspot_item.f_source_channel_item_ids_json IS '所有来源渠道事实 ID 数组';
COMMENT ON COLUMN tb_hotspot_item.f_heat_score IS '全网事件热度分，范围 0-250，按全部独立平台递减加权';
COMMENT ON COLUMN tb_hotspot_item.f_heat_change IS '最近一次观测相对上一次统一热度分的变化';
COMMENT ON COLUMN tb_hotspot_item.f_heat_score_time IS '当前统一热度分计算时间';
COMMENT ON COLUMN tb_hotspot_item.f_channel_coverage_count IS '当前不同渠道覆盖数，由来源条目关联渠道后去重计算';
COMMENT ON COLUMN tb_hotspot_item.f_platform_coverage_count IS '当前覆盖平台数';
COMMENT ON COLUMN tb_hotspot_item.f_trend_status IS '趋势状态：new、rising、burst、stable、falling、expired';
COMMENT ON COLUMN tb_hotspot_item.f_first_seen_time IS '首次出现时间';
COMMENT ON COLUMN tb_hotspot_item.f_last_seen_time IS '最近出现时间';
COMMENT ON COLUMN tb_hotspot_item.f_display_status IS '展示状态：active、expired、suppressed';
COMMENT ON COLUMN tb_hotspot_item.f_suppression_reason IS '抑制展示原因';
COMMENT ON COLUMN tb_hotspot_item.f_merge_evidence_json IS '跨渠道合并证据';

CREATE UNIQUE INDEX ux_tb_hotspot_item_key
    ON tb_hotspot_item (f_hotspot_key)
    WHERE f_deleted = 0;
CREATE UNIQUE INDEX ux_tb_hotspot_item_fingerprint
    ON tb_hotspot_item (f_item_fingerprint)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_hotspot_item_heat
    ON tb_hotspot_item (f_display_status, f_heat_score DESC, f_last_seen_time DESC, f_id DESC)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_hotspot_item_heat_change
    ON tb_hotspot_item (f_display_status, f_heat_change DESC, f_last_seen_time DESC, f_id DESC)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_hotspot_item_heat_time
    ON tb_hotspot_item (f_display_status, f_heat_score_time DESC, f_id DESC)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_hotspot_item_heat_recalc_dirty
    ON tb_hotspot_item (f_id)
    WHERE f_deleted = 0
      AND f_display_status IN ('active', 'suppressed')
      AND f_refresh_time = 1;
CREATE INDEX idx_tb_hotspot_item_trend
    ON tb_hotspot_item (f_trend_status, f_last_seen_time DESC, f_id DESC)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_hotspot_item_primary
    ON tb_hotspot_item (f_primary_channel_item_id)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_hotspot_item_sources
    ON tb_hotspot_item USING gin (f_source_channel_item_ids_json)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_hotspot_item_search
    ON tb_hotspot_item USING gin (
        (
            COALESCE(f_title, '')
            || ' '
            || COALESCE(f_summary, '')
        ) gin_trgm_ops
    )
    WHERE f_deleted = 0;

DROP TABLE IF EXISTS tb_inspiration_collect_record;
CREATE TABLE tb_inspiration_collect_record (
    f_id bigint PRIMARY KEY,
    f_channel_id bigint NOT NULL,
    f_workspace_id bigint,
    f_job_id bigint NOT NULL,
    f_execution_token varchar(64) NOT NULL,
    f_collect_mode varchar(32) NOT NULL,
    f_adapter_code varchar(128) NOT NULL,
    f_auth_mode varchar(32) NOT NULL DEFAULT 'none',
    f_channel_config_schema_version varchar(64) NOT NULL,
    f_channel_config_hash varchar(64) NOT NULL,
    f_execution_snapshot_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_source_revision varchar(255) NOT NULL DEFAULT 'unknown',
    f_input_checkpoint_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_output_checkpoint_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_trigger_type varchar(32) NOT NULL DEFAULT 'schedule',
    f_record_type varchar(32) NOT NULL DEFAULT 'collect',
    f_snapshot_authoritative boolean NOT NULL DEFAULT false,
    f_stage varchar(32) NOT NULL DEFAULT 'fetching',
    f_status varchar(32) NOT NULL DEFAULT 'running',
    f_status_reason varchar(128) NOT NULL DEFAULT 'none',
    f_started_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_finished_time timestamp without time zone,
    f_fetched_count integer NOT NULL DEFAULT 0,
    f_valid_count integer NOT NULL DEFAULT 0,
    f_invalid_count integer NOT NULL DEFAULT 0,
    f_inserted_count integer NOT NULL DEFAULT 0,
    f_updated_count integer NOT NULL DEFAULT 0,
    f_unchanged_count integer NOT NULL DEFAULT 0,
    f_normalized_count integer NOT NULL DEFAULT 0,
    f_failed_count integer NOT NULL DEFAULT 0,
    f_skipped_count integer NOT NULL DEFAULT 0,
    f_observation_count integer NOT NULL DEFAULT 0,
    f_payload_bytes bigint NOT NULL DEFAULT 0,
    f_quality_score numeric(8, 4) NOT NULL DEFAULT 0,
    f_quality_level varchar(32) NOT NULL DEFAULT 'unknown',
    f_quality_reason varchar(512) NOT NULL DEFAULT 'not_evaluated',
    f_risk_type varchar(64) NOT NULL DEFAULT 'none',
    f_risk_level varchar(32) NOT NULL DEFAULT 'normal',
    f_next_action varchar(128) NOT NULL DEFAULT 'none',
    f_risk_evidence_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_error_code varchar(128) NOT NULL DEFAULT 'none',
    f_error_message varchar(1024) NOT NULL DEFAULT '',
    f_diagnostic_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted integer NOT NULL DEFAULT 0,
    f_create_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE tb_inspiration_collect_record IS '渠道采集记录表，一个渠道执行一次采集、验证、导入、补采或重试对应一条记录';
COMMENT ON COLUMN tb_inspiration_collect_record.f_channel_id IS '渠道 ID';
COMMENT ON COLUMN tb_inspiration_collect_record.f_workspace_id IS 'Workspace 私有渠道采集所属 Workspace ID，系统渠道采集为空';
COMMENT ON COLUMN tb_inspiration_collect_record.f_job_id IS '关联 Job ID';
COMMENT ON COLUMN tb_inspiration_collect_record.f_execution_token IS '本次 Job 领取令牌，终态和渠道 checkpoint 只能由相同令牌提交';
COMMENT ON COLUMN tb_inspiration_collect_record.f_collect_mode IS '本次采集模式快照';
COMMENT ON COLUMN tb_inspiration_collect_record.f_adapter_code IS '本次 adapter code 快照';
COMMENT ON COLUMN tb_inspiration_collect_record.f_auth_mode IS '本次认证模式快照';
COMMENT ON COLUMN tb_inspiration_collect_record.f_channel_config_schema_version IS '渠道配置结构版本快照';
COMMENT ON COLUMN tb_inspiration_collect_record.f_channel_config_hash IS '渠道配置摘要快照';
COMMENT ON COLUMN tb_inspiration_collect_record.f_execution_snapshot_json IS '本次实际使用的脱敏执行配置和七类 profile 完整快照';
COMMENT ON COLUMN tb_inspiration_collect_record.f_source_revision IS 'Git commit、release、数据集版本或外部导入版本';
COMMENT ON COLUMN tb_inspiration_collect_record.f_input_checkpoint_json IS '执行前增量游标';
COMMENT ON COLUMN tb_inspiration_collect_record.f_output_checkpoint_json IS '执行成功后产生的新增量游标';
COMMENT ON COLUMN tb_inspiration_collect_record.f_trigger_type IS '触发方式：schedule、manual、retry、first_follow';
COMMENT ON COLUMN tb_inspiration_collect_record.f_record_type IS '记录类型：collect、validate、import、backfill';
COMMENT ON COLUMN tb_inspiration_collect_record.f_snapshot_authoritative IS '本次结果是否是可推进渠道完整快照指针的权威快照，成功空结果也可为 true';
COMMENT ON COLUMN tb_inspiration_collect_record.f_stage IS '执行阶段：fetching、parsing、persisting、finalizing、completed';
COMMENT ON COLUMN tb_inspiration_collect_record.f_status IS '执行状态：running、succeeded、partial_failed、failed、skipped、timeout、canceled';
COMMENT ON COLUMN tb_inspiration_collect_record.f_status_reason IS '结束或跳过原因代码';
COMMENT ON COLUMN tb_inspiration_collect_record.f_started_time IS '实际开始时间';
COMMENT ON COLUMN tb_inspiration_collect_record.f_finished_time IS '实际完成时间';
COMMENT ON COLUMN tb_inspiration_collect_record.f_fetched_count IS '抓取条目数量';
COMMENT ON COLUMN tb_inspiration_collect_record.f_valid_count IS '有效条目数量';
COMMENT ON COLUMN tb_inspiration_collect_record.f_invalid_count IS '校验不通过条目数量';
COMMENT ON COLUMN tb_inspiration_collect_record.f_inserted_count IS '新增渠道事实数量';
COMMENT ON COLUMN tb_inspiration_collect_record.f_updated_count IS '更新渠道事实数量';
COMMENT ON COLUMN tb_inspiration_collect_record.f_unchanged_count IS '重复命中且事实未变化数量';
COMMENT ON COLUMN tb_inspiration_collect_record.f_normalized_count IS '成功关联到归一化热点的热榜渠道条目数量';
COMMENT ON COLUMN tb_inspiration_collect_record.f_failed_count IS '单条处理失败数量';
COMMENT ON COLUMN tb_inspiration_collect_record.f_skipped_count IS '跳过数量';
COMMENT ON COLUMN tb_inspiration_collect_record.f_observation_count IS '本次写入的命中和掉榜补点 observation 总数';
COMMENT ON COLUMN tb_inspiration_collect_record.f_payload_bytes IS '本次抓取或导入接收的原始载荷总字节数';
COMMENT ON COLUMN tb_inspiration_collect_record.f_quality_score IS '本次数据质量分';
COMMENT ON COLUMN tb_inspiration_collect_record.f_quality_level IS '质量等级：unknown、excellent、stable、warning、risk、blocked';
COMMENT ON COLUMN tb_inspiration_collect_record.f_quality_reason IS '质量评估原因';
COMMENT ON COLUMN tb_inspiration_collect_record.f_risk_type IS '本次主要风险类型';
COMMENT ON COLUMN tb_inspiration_collect_record.f_risk_level IS '风险等级：normal、warning、risk、blocked';
COMMENT ON COLUMN tb_inspiration_collect_record.f_next_action IS '建议动作代码';
COMMENT ON COLUMN tb_inspiration_collect_record.f_risk_evidence_json IS '风险证据摘要';
COMMENT ON COLUMN tb_inspiration_collect_record.f_error_code IS '脱敏错误码';
COMMENT ON COLUMN tb_inspiration_collect_record.f_error_message IS '脱敏错误摘要';
COMMENT ON COLUMN tb_inspiration_collect_record.f_diagnostic_json IS '诊断信息';

CREATE INDEX idx_tb_inspiration_collect_record_channel
    ON tb_inspiration_collect_record (f_channel_id, f_started_time DESC, f_id DESC)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_collect_record_workspace_channel
    ON tb_inspiration_collect_record (f_workspace_id, f_channel_id, f_started_time DESC, f_id DESC)
    WHERE f_workspace_id IS NOT NULL AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_collect_record_status
    ON tb_inspiration_collect_record (f_status, f_started_time, f_id)
    WHERE f_deleted = 0;
CREATE UNIQUE INDEX ux_tb_inspiration_collect_record_job
    ON tb_inspiration_collect_record (f_job_id)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_collect_record_risk
    ON tb_inspiration_collect_record (f_risk_level, f_started_time DESC, f_id DESC)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_collect_record_finished
    ON tb_inspiration_collect_record (f_finished_time, f_id)
    WHERE f_finished_time IS NOT NULL AND f_deleted = 0;

DROP TABLE IF EXISTS tb_inspiration_item_observation CASCADE;
CREATE TABLE tb_inspiration_item_observation (
    f_observation_date date NOT NULL,
    f_id bigint NOT NULL,
    f_workspace_id bigint,
    f_collect_record_id bigint NOT NULL,
    f_channel_item_id bigint NOT NULL,
    f_hotspot_item_id bigint,
    f_captured_time timestamp without time zone NOT NULL,
    f_hit_in_record boolean NOT NULL,
    f_rank_no integer,
    f_heat_rank_no integer NOT NULL DEFAULT 0,
    f_heat_source varchar(32),
    f_raw_heat_text varchar(128),
    f_raw_heat_value numeric(20, 4),
    f_heat_score numeric(20, 4),
    f_channel_coverage_count integer,
    f_platform_coverage_count integer,
    f_trend_status varchar(32),
    f_observation_status varchar(32),
    f_observation_reason varchar(255),
    f_miss_count integer NOT NULL DEFAULT 0,
    f_heat_confidence numeric(8, 4),
    f_heat_reason varchar(512),
    f_metric_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_tracking_tier varchar(32),
    f_tracking_until timestamp without time zone,
    f_create_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_tb_inspiration_item_observation PRIMARY KEY (f_observation_date, f_id),
    CONSTRAINT ux_tb_inspiration_item_observation_record UNIQUE (
        f_observation_date,
        f_collect_record_id,
        f_channel_item_id
    )
) PARTITION BY RANGE (f_observation_date);

COMMENT ON TABLE tb_inspiration_item_observation IS '采集记录条目关系和热榜排名、热度、掉榜跟踪时间序列表';
COMMENT ON COLUMN tb_inspiration_item_observation.f_observation_date IS '观测分区日期，与 captured_time 业务日期一致';
COMMENT ON COLUMN tb_inspiration_item_observation.f_workspace_id IS 'Workspace 私有渠道观测所属 Workspace ID，系统渠道观测为空';
COMMENT ON COLUMN tb_inspiration_item_observation.f_collect_record_id IS '采集记录 ID';
COMMENT ON COLUMN tb_inspiration_item_observation.f_channel_item_id IS '渠道事实 ID';
COMMENT ON COLUMN tb_inspiration_item_observation.f_hotspot_item_id IS '归一化热点 ID，订阅内容为空';
COMMENT ON COLUMN tb_inspiration_item_observation.f_captured_time IS '实际采样时间';
COMMENT ON COLUMN tb_inspiration_item_observation.f_hit_in_record IS '本次采集结果是否真实命中该条目';
COMMENT ON COLUMN tb_inspiration_item_observation.f_rank_no IS '本次渠道内排名，订阅和掉榜补点为空';
COMMENT ON COLUMN tb_inspiration_item_observation.f_heat_rank_no IS '该采样时刻按统一热度分计算的全网排名，0 表示无有效排名';
COMMENT ON COLUMN tb_inspiration_item_observation.f_heat_source IS '热榜热度来源：observed、estimated、mixed、not_available；订阅为空';
COMMENT ON COLUMN tb_inspiration_item_observation.f_raw_heat_text IS '本次原始热度文本';
COMMENT ON COLUMN tb_inspiration_item_observation.f_raw_heat_value IS '本次原始热度数值';
COMMENT ON COLUMN tb_inspiration_item_observation.f_heat_score IS '本次全网事件热度快照；订阅内容为空';
COMMENT ON COLUMN tb_inspiration_item_observation.f_channel_coverage_count IS '本次归一化热点覆盖渠道数';
COMMENT ON COLUMN tb_inspiration_item_observation.f_platform_coverage_count IS '本次归一化热点覆盖平台数';
COMMENT ON COLUMN tb_inspiration_item_observation.f_trend_status IS '热榜趋势状态，订阅为空';
COMMENT ON COLUMN tb_inspiration_item_observation.f_observation_status IS '热榜观测状态：observed、off_board、stale、expired、deleted、retracted；订阅为空';
COMMENT ON COLUMN tb_inspiration_item_observation.f_observation_reason IS '观测、缺失、掉榜或过期原因';
COMMENT ON COLUMN tb_inspiration_item_observation.f_miss_count IS '连续未在成功采集结果中出现次数';
COMMENT ON COLUMN tb_inspiration_item_observation.f_heat_confidence IS '热度可信度';
COMMENT ON COLUMN tb_inspiration_item_observation.f_heat_reason IS '热度计算依据';
COMMENT ON COLUMN tb_inspiration_item_observation.f_metric_json IS '本条观测来源指标快照';
COMMENT ON COLUMN tb_inspiration_item_observation.f_tracking_tier IS '热榜掉榜跟踪层级：active、decay、archive；订阅为空';
COMMENT ON COLUMN tb_inspiration_item_observation.f_tracking_until IS '掉榜继续跟踪截止时间';

CREATE INDEX idx_tb_inspiration_item_observation_record
    ON tb_inspiration_item_observation (f_collect_record_id, f_hit_in_record, f_channel_item_id);
CREATE INDEX idx_tb_inspiration_item_observation_workspace_record
    ON tb_inspiration_item_observation (
        f_workspace_id,
        f_collect_record_id,
        f_hit_in_record,
        f_channel_item_id
    )
    WHERE f_workspace_id IS NOT NULL;
CREATE INDEX idx_tb_inspiration_item_observation_channel_item
    ON tb_inspiration_item_observation (f_channel_item_id, f_captured_time DESC, f_id DESC);
CREATE INDEX idx_tb_inspiration_item_observation_hotspot
    ON tb_inspiration_item_observation (f_hotspot_item_id, f_captured_time DESC, f_id DESC)
    WHERE f_hotspot_item_id IS NOT NULL;
CREATE INDEX idx_tb_inspiration_item_observation_pending_heat_rank
    ON tb_inspiration_item_observation (f_captured_time, f_id)
    WHERE f_heat_rank_no = 0
      AND f_hit_in_record = true
      AND f_hotspot_item_id IS NOT NULL
      AND f_observation_status = 'observed';

CREATE OR REPLACE FUNCTION fn_inspiration_ensure_item_observation_partition(p_observation_date date)
RETURNS void
LANGUAGE plpgsql
AS $$
DECLARE
    partition_name text;
    partition_start date;
    partition_end date;
BEGIN
    partition_start := p_observation_date;
    partition_end := p_observation_date + 1;
    partition_name := format(
        'tb_inspiration_item_observation_%s',
        to_char(partition_start, 'YYYYMMDD')
    );
    EXECUTE format(
        'CREATE TABLE IF NOT EXISTS %I PARTITION OF tb_inspiration_item_observation '
        'FOR VALUES FROM (%L) TO (%L)',
        partition_name,
        partition_start,
        partition_end
    );
END;
$$;

COMMENT ON FUNCTION fn_inspiration_ensure_item_observation_partition(date)
    IS '创建指定日期的灵感条目观测分区，由调度和保留任务提前调用';

CREATE OR REPLACE FUNCTION fn_inspiration_drop_expired_item_observation_partitions(p_cutoff_date date)
RETURNS integer
LANGUAGE plpgsql
AS $$
DECLARE
    partition_record record;
    partition_date date;
    dropped_count integer := 0;
BEGIN
    FOR partition_record IN
        SELECT child.relname AS partition_name
        FROM pg_inherits inheritance
        JOIN pg_class parent ON parent.oid = inheritance.inhparent
        JOIN pg_class child ON child.oid = inheritance.inhrelid
        WHERE parent.relname = 'tb_inspiration_item_observation'
          AND child.relname ~ '^tb_inspiration_item_observation_[0-9]{8}$'
    LOOP
        partition_date := to_date(right(partition_record.partition_name, 8), 'YYYYMMDD');
        IF partition_date < p_cutoff_date THEN
            EXECUTE format('DROP TABLE IF EXISTS %I', partition_record.partition_name);
            dropped_count := dropped_count + 1;
        END IF;
    END LOOP;
    RETURN dropped_count;
END;
$$;

COMMENT ON FUNCTION fn_inspiration_drop_expired_item_observation_partitions(date)
    IS '整分区删除最早保留日期之前的灵感条目观测历史';

DO $$
DECLARE
    day_offset integer;
BEGIN
    FOR day_offset IN -7..7 LOOP
        PERFORM fn_inspiration_ensure_item_observation_partition(CURRENT_DATE + day_offset);
    END LOOP;
END;
$$;

DROP TABLE IF EXISTS tb_inspiration_industry;
CREATE TABLE tb_inspiration_industry (
    f_id bigint PRIMARY KEY,
    f_classification_scope varchar(32) NOT NULL DEFAULT 'content',
    f_industry_key varchar(64) NOT NULL,
    f_industry_name varchar(128) NOT NULL,
    f_parent_id bigint,
    f_path_key varchar(255) NOT NULL,
    f_level integer NOT NULL DEFAULT 1,
    f_visible boolean NOT NULL DEFAULT true,
    f_sort_weight integer NOT NULL DEFAULT 0,
    f_lifecycle_status varchar(32) NOT NULL DEFAULT 'active',
    f_keyword_json jsonb NOT NULL DEFAULT '[]'::jsonb,
    f_negative_keyword_json jsonb NOT NULL DEFAULT '[]'::jsonb,
    f_ambiguous_terms_json jsonb NOT NULL DEFAULT '[]'::jsonb,
    f_match_weight integer NOT NULL DEFAULT 100,
    f_description text NOT NULL DEFAULT '',
    f_meta_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_operator_user_id bigint,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted integer NOT NULL DEFAULT 0,
    f_create_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE tb_inspiration_industry IS '灵感行业字典和匹配规则表';
COMMENT ON COLUMN tb_inspiration_industry.f_classification_scope IS '分类作用域：source 表示平台和渠道的内容场景，content 表示渠道内容和归一化热点的主题行业';
COMMENT ON COLUMN tb_inspiration_industry.f_industry_key IS '行业稳定 key';
COMMENT ON COLUMN tb_inspiration_industry.f_industry_name IS '行业展示名称';
COMMENT ON COLUMN tb_inspiration_industry.f_parent_id IS '父行业 ID';
COMMENT ON COLUMN tb_inspiration_industry.f_path_key IS '行业层级路径 key';
COMMENT ON COLUMN tb_inspiration_industry.f_level IS '行业层级';
COMMENT ON COLUMN tb_inspiration_industry.f_visible IS '是否在前台可见';
COMMENT ON COLUMN tb_inspiration_industry.f_sort_weight IS '展示排序';
COMMENT ON COLUMN tb_inspiration_industry.f_lifecycle_status IS '生命周期状态：active、disabled';
COMMENT ON COLUMN tb_inspiration_industry.f_keyword_json IS '正向关键词数组';
COMMENT ON COLUMN tb_inspiration_industry.f_negative_keyword_json IS '排除关键词数组';
COMMENT ON COLUMN tb_inspiration_industry.f_ambiguous_terms_json IS '歧义词数组';
COMMENT ON COLUMN tb_inspiration_industry.f_match_weight IS '行业匹配权重';
COMMENT ON COLUMN tb_inspiration_industry.f_description IS '行业说明';
COMMENT ON COLUMN tb_inspiration_industry.f_meta_json IS '低频扩展信息';
COMMENT ON COLUMN tb_inspiration_industry.f_operator_user_id IS '最近操作用户 ID';

CREATE UNIQUE INDEX ux_tb_inspiration_industry_key
    ON tb_inspiration_industry (f_classification_scope, f_industry_key)
    WHERE f_deleted = 0;
CREATE UNIQUE INDEX ux_tb_inspiration_industry_path
    ON tb_inspiration_industry (f_classification_scope, f_path_key)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_industry_parent
    ON tb_inspiration_industry (f_classification_scope, f_parent_id, f_sort_weight, f_id)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_industry_visible
    ON tb_inspiration_industry (
        f_classification_scope,
        f_lifecycle_status,
        f_visible,
        f_sort_weight,
        f_id
    )
    WHERE f_deleted = 0;

DROP TABLE IF EXISTS tb_inspiration_item_industry;
DROP TABLE IF EXISTS tb_inspiration_industry_relation;
CREATE TABLE tb_inspiration_industry_relation (
    f_id bigint PRIMARY KEY,
    f_workspace_id bigint,
    f_target_type varchar(32) NOT NULL,
    f_target_id bigint NOT NULL,
    f_target_fingerprint varchar(64) NOT NULL,
    f_industry_id bigint NOT NULL,
    f_is_primary boolean NOT NULL DEFAULT false,
    f_match_type varchar(32) NOT NULL DEFAULT 'keyword',
    f_confidence numeric(8, 4) NOT NULL DEFAULT 0,
    f_evidence_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_classifier_version varchar(64) NOT NULL DEFAULT 'unknown',
    f_industry_profile_id bigint,
    f_operator_user_id bigint,
    f_corrected_time timestamp without time zone,
    f_correction_reason varchar(512) NOT NULL DEFAULT 'none',
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted integer NOT NULL DEFAULT 0,
    f_create_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE tb_inspiration_industry_relation IS '平台、渠道、渠道内容或归一化热点与分类字典的统一关系表';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_workspace_id IS 'Workspace 私有渠道或内容分类所属 Workspace ID，系统平台、系统渠道和公共热点分类为空';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_target_type IS '分类目标类型：platform、channel、channel_item、hotspot_item';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_target_id IS '分类目标 ID';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_target_fingerprint IS '分类时使用的平台目录、渠道配置或内容指纹，用于判断分类证据是否过期';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_industry_id IS '分类字典 ID';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_is_primary IS '是否目标主分类';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_match_type IS '分类方式：official、feed、search、aggregate、keyword、model、manual、default';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_confidence IS '分类置信度';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_evidence_json IS '官方页面、Feed 样本、搜索结果、模型解释、聚合过程和人工依据';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_classifier_version IS '分类器、模型或聚合版本';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_industry_profile_id IS '不可变行业配置 profile ID，手工分类允许为空';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_operator_user_id IS '人工纠偏用户 ID';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_corrected_time IS '人工纠偏时间';
COMMENT ON COLUMN tb_inspiration_industry_relation.f_correction_reason IS '人工纠偏原因';

CREATE UNIQUE INDEX ux_tb_inspiration_industry_relation_pair
    ON tb_inspiration_industry_relation (f_target_type, f_target_id, f_industry_id)
    WHERE f_deleted = 0;
CREATE UNIQUE INDEX ux_tb_inspiration_industry_relation_primary
    ON tb_inspiration_industry_relation (f_target_type, f_target_id)
    WHERE f_is_primary = true AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_industry_relation_industry
    ON tb_inspiration_industry_relation (f_industry_id, f_target_type, f_target_id)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_industry_relation_target
    ON tb_inspiration_industry_relation (f_target_type, f_target_id)
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_industry_relation_workspace_target
    ON tb_inspiration_industry_relation (f_workspace_id, f_target_type, f_target_id)
    WHERE f_workspace_id IS NOT NULL AND f_deleted = 0;

CREATE INDEX idx_tb_inspiration_industry_relation_retention
    ON tb_inspiration_industry_relation (f_target_type, f_target_id, f_match_type);
COMMENT ON INDEX idx_tb_inspiration_industry_relation_retention IS '保留清理按目标检查人工分类及删除自动关系，覆盖已逻辑删除记录';

DROP TABLE IF EXISTS tb_inspiration_config_profile;
CREATE TABLE tb_inspiration_config_profile (
    f_id bigint PRIMARY KEY,
    f_config_type varchar(32) NOT NULL,
    f_scope_type varchar(32) NOT NULL DEFAULT 'global',
    f_scope_key varchar(128) NOT NULL DEFAULT 'global',
    f_config_version varchar(64) NOT NULL,
    f_schema_version varchar(64) NOT NULL DEFAULT 'inspiration-profile-v1',
    f_config_hash varchar(64) NOT NULL,
    f_status varchar(32) NOT NULL DEFAULT 'draft',
    f_title varchar(255) NOT NULL,
    f_summary text NOT NULL DEFAULT '',
    f_config_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_impact_preview_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    f_base_config_id bigint,
    f_previous_config_id bigint,
    f_change_reason varchar(512) NOT NULL DEFAULT 'none',
    f_published_time timestamp without time zone,
    f_archived_time timestamp without time zone,
    f_operator_user_id bigint,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted integer NOT NULL DEFAULT 0,
    f_create_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE tb_inspiration_config_profile IS '灵感采集、归一化、热度、行业、质量、保留和订阅规则不可变版本表';
COMMENT ON COLUMN tb_inspiration_config_profile.f_config_type IS '配置类型：collection、dedup、heat、industry、quality、retention、subscription';
COMMENT ON COLUMN tb_inspiration_config_profile.f_scope_type IS '作用域类型：global、platform、channel、inspiration_type';
COMMENT ON COLUMN tb_inspiration_config_profile.f_scope_key IS '作用域稳定 key';
COMMENT ON COLUMN tb_inspiration_config_profile.f_config_version IS '不可变配置版本号';
COMMENT ON COLUMN tb_inspiration_config_profile.f_schema_version IS '配置 JSON schema 版本';
COMMENT ON COLUMN tb_inspiration_config_profile.f_config_hash IS '规范配置内容 SHA-256';
COMMENT ON COLUMN tb_inspiration_config_profile.f_status IS '配置状态：draft、published、archived';
COMMENT ON COLUMN tb_inspiration_config_profile.f_title IS '配置标题';
COMMENT ON COLUMN tb_inspiration_config_profile.f_summary IS '配置摘要';
COMMENT ON COLUMN tb_inspiration_config_profile.f_config_json IS '配置内容';
COMMENT ON COLUMN tb_inspiration_config_profile.f_impact_preview_json IS '发布前影响范围和风险预览';
COMMENT ON COLUMN tb_inspiration_config_profile.f_base_config_id IS '草稿基于的配置版本 ID';
COMMENT ON COLUMN tb_inspiration_config_profile.f_previous_config_id IS '当前发布版本替换的上一版本 ID';
COMMENT ON COLUMN tb_inspiration_config_profile.f_change_reason IS '修改、发布或回滚原因';
COMMENT ON COLUMN tb_inspiration_config_profile.f_published_time IS '发布时间';
COMMENT ON COLUMN tb_inspiration_config_profile.f_archived_time IS '归档时间';
COMMENT ON COLUMN tb_inspiration_config_profile.f_operator_user_id IS '最近操作用户 ID';

CREATE UNIQUE INDEX ux_tb_inspiration_config_profile_version
    ON tb_inspiration_config_profile (
        f_config_type,
        f_scope_type,
        f_scope_key,
        f_config_version
    )
    WHERE f_deleted = 0;
CREATE UNIQUE INDEX ux_tb_inspiration_config_profile_draft
    ON tb_inspiration_config_profile (f_config_type, f_scope_type, f_scope_key)
    WHERE f_status = 'draft' AND f_deleted = 0;
CREATE UNIQUE INDEX ux_tb_inspiration_config_profile_published
    ON tb_inspiration_config_profile (f_config_type, f_scope_type, f_scope_key)
    WHERE f_status = 'published' AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_config_profile_status
    ON tb_inspiration_config_profile (
        f_config_type,
        f_scope_type,
        f_scope_key,
        f_status,
        f_update_time DESC,
        f_id DESC
    )
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_config_profile_hash
    ON tb_inspiration_config_profile (f_config_hash)
    WHERE f_deleted = 0;

DROP TABLE IF EXISTS tb_inspiration_user_follow;
CREATE TABLE tb_inspiration_user_follow (
    f_id bigint PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_user_id bigint NOT NULL,
    f_follow_scene varchar(32) NOT NULL,
    f_target_type varchar(32) NOT NULL,
    f_target_id bigint NOT NULL,
    f_inspiration_type varchar(32) NOT NULL,
    f_custom_title varchar(255) NOT NULL DEFAULT '',
    f_category varchar(1024) NOT NULL DEFAULT '',
    f_is_private boolean NOT NULL DEFAULT false,
    f_hide_from_timeline boolean NOT NULL DEFAULT false,
    f_follow_status varchar(32) NOT NULL DEFAULT 'active',
    f_activation_plan_id varchar(64) NOT NULL DEFAULT 'none',
    f_followed_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_unfollowed_time timestamp without time zone,
    f_pinned boolean NOT NULL DEFAULT false,
    f_sort_weight integer NOT NULL DEFAULT 0,
    f_last_read_channel_item_id bigint,
    f_last_read_feed_time timestamp without time zone,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted integer NOT NULL DEFAULT 0,
    f_create_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE tb_inspiration_user_follow IS '用户对热榜平台、热榜渠道和订阅渠道的关注、排序和阅读状态表';
COMMENT ON COLUMN tb_inspiration_user_follow.f_workspace_id IS '当前 Workspace ID';
COMMENT ON COLUMN tb_inspiration_user_follow.f_user_id IS '当前用户 ID';
COMMENT ON COLUMN tb_inspiration_user_follow.f_follow_scene IS '关注场景：hotlist、subscription';
COMMENT ON COLUMN tb_inspiration_user_follow.f_target_type IS '关注目标类型：platform、channel';
COMMENT ON COLUMN tb_inspiration_user_follow.f_target_id IS '平台或渠道 ID';
COMMENT ON COLUMN tb_inspiration_user_follow.f_inspiration_type IS '用户菜单分类：hotlist、article、social、image、video、audio';
COMMENT ON COLUMN tb_inspiration_user_follow.f_custom_title IS '个人订阅别名，不修改共享渠道名称';
COMMENT ON COLUMN tb_inspiration_user_follow.f_category IS '个人订阅目录路径，OPML 层级以 / 分隔';
COMMENT ON COLUMN tb_inspiration_user_follow.f_is_private IS '个人订阅隐私偏好，关注关系始终按 Workspace 和用户隔离';
COMMENT ON COLUMN tb_inspiration_user_follow.f_hide_from_timeline IS '不在聚合订阅时间线展示，仍可直接阅读此渠道';
COMMENT ON COLUMN tb_inspiration_user_follow.f_follow_status IS '关注状态：active、inactive';
COMMENT ON COLUMN tb_inspiration_user_follow.f_activation_plan_id IS '首次订阅激活计划 ID；非批量激活为 none';
COMMENT ON COLUMN tb_inspiration_user_follow.f_followed_time IS '本次关注或重新关注时间';
COMMENT ON COLUMN tb_inspiration_user_follow.f_unfollowed_time IS '最近一次取消关注时间，active 时为空';
COMMENT ON COLUMN tb_inspiration_user_follow.f_pinned IS '是否置顶';
COMMENT ON COLUMN tb_inspiration_user_follow.f_sort_weight IS '用户手工排序权重';
COMMENT ON COLUMN tb_inspiration_user_follow.f_last_read_channel_item_id IS '订阅频道最近已读渠道条目 ID';
COMMENT ON COLUMN tb_inspiration_user_follow.f_last_read_feed_time IS '订阅频道最近已读稳定 feed_time';

CREATE UNIQUE INDEX ux_tb_inspiration_user_follow_target
    ON tb_inspiration_user_follow (
        f_workspace_id,
        f_user_id,
        f_follow_scene,
        f_target_type,
        f_target_id
    )
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_user_follow_menu
    ON tb_inspiration_user_follow (
        f_workspace_id,
        f_user_id,
        f_follow_scene,
        f_follow_status,
        f_inspiration_type,
        f_pinned DESC,
        f_sort_weight,
        f_id
    )
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_user_follow_target_count
    ON tb_inspiration_user_follow (
        f_target_type,
        f_target_id,
        f_follow_scene,
        f_follow_status,
        f_workspace_id
    )
    WHERE f_deleted = 0;
CREATE INDEX idx_tb_inspiration_user_follow_workspace_channel
    ON tb_inspiration_user_follow (f_workspace_id, f_target_id, f_follow_status, f_user_id)
    WHERE f_target_type = 'channel' AND f_deleted = 0;
CREATE INDEX idx_tb_inspiration_user_follow_activation_plan
    ON tb_inspiration_user_follow (
        f_workspace_id,
        f_user_id,
        f_activation_plan_id,
        f_follow_status,
        f_id
    )
    WHERE f_follow_scene = 'subscription'
      AND f_target_type = 'channel'
      AND f_activation_plan_id <> 'none'
      AND f_deleted = 0;

DO $$
DECLARE
    business_table text;
BEGIN
    FOREACH business_table IN ARRAY ARRAY[
        'tb_inspiration_platform',
        'tb_inspiration_channel',
        'tb_inspiration_channel_item',
        'tb_hotspot_item',
        'tb_inspiration_collect_record',
        'tb_inspiration_industry',
        'tb_inspiration_industry_relation',
        'tb_inspiration_config_profile',
        'tb_inspiration_user_follow'
    ]
    LOOP
        EXECUTE format('COMMENT ON COLUMN %I.f_id IS %L', business_table, '主键 ID');
        EXECUTE format('COMMENT ON COLUMN %I.f_refresh_time IS %L', business_table, '数据刷新时间戳或刷新标记');
        EXECUTE format('COMMENT ON COLUMN %I.f_version IS %L', business_table, '乐观锁版本号');
        EXECUTE format('COMMENT ON COLUMN %I.f_deleted IS %L', business_table, '逻辑删除标记：0 有效，非 0 已删除');
        EXECUTE format('COMMENT ON COLUMN %I.f_create_time IS %L', business_table, '创建时间');
        EXECUTE format('COMMENT ON COLUMN %I.f_update_time IS %L', business_table, '更新时间');
    END LOOP;
END;
$$;

COMMENT ON COLUMN tb_inspiration_item_observation.f_id IS '观测记录 ID';
COMMENT ON COLUMN tb_inspiration_item_observation.f_create_time IS '创建时间';

COMMENT ON COLUMN tb_inspiration_websub_subscription.f_id IS 'WebSub 技术状态主键 ID';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_refresh_time IS '数据刷新时间戳或刷新标记';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_deleted IS '逻辑删除标记：0 有效，非 0 已删除';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_inspiration_websub_subscription.f_update_time IS '更新时间';

-- 订阅发现目录。平台从当前可发现的频道聚合，同一频道只计入一个公开分类。
CREATE OR REPLACE VIEW v_inspiration_discovery_topic AS
SELECT * FROM (VALUES
    (1, 'news', '新闻', ARRAY['news','traditional-media','world','international','society','military']),
    (2, 'social', '社交', ARRAY['social','social-media']),
    (3, 'forum', '论坛', ARRAY['bbs','forum']),
    (4, 'blog', '博客', ARRAY['blog']),
    (5, 'technology', '科技', ARRAY['technology','ai','hardware','internet']),
    (6, 'development', '编程', ARRAY['development','programming','frontend','infra']),
    (7, 'security', '网络安全', ARRAY['security']),
    (8, 'software-update', '软件更新', ARRAY['program-update']),
    (9, 'finance', '财经', ARRAY['finance','business','branding','market']),
    (10, 'public', '政务', ARRAY['government','public','law']),
    (11, 'education', '教育', ARRAY['education','study','university','campus']),
    (12, 'science', '科学', ARRAY['science','journal','papers','environment']),
    (13, 'culture', '阅读', ARRAY['reading','culture','history','fiction']),
    (14, 'design', '设计', ARRAY['design']),
    (15, 'photo', '图片', ARRAY['photo','picture']),
    (16, 'entertainment', '影视', ARRAY['film_tv','entertainment','film']),
    (17, 'video', '视频', ARRAY['video','live']),
    (18, 'music', '音乐', ARRAY['music']),
    (19, 'audio', '播客', ARRAY['podcast','radio','audio']),
    (20, 'anime', '动漫', ARRAY['anime','comic']),
    (21, 'game', '游戏', ARRAY['game']),
    (22, 'sport', '体育', ARRAY['sport','sports','football','basketball']),
    (23, 'lifestyle', '购物', ARRAY['shopping','consumer','lifestyle']),
    (24, 'travel', '出行', ARRAY['travel','mobility','rail']),
    (25, 'life', '生活', ARRAY['food','home','parenting','family','health','fashion','weather','forecast','housing'])
) AS topics(sort_order, topic_key, label, source_keys);

CREATE OR REPLACE VIEW v_inspiration_discovery_channel_topic AS
SELECT c.f_id AS channel_id, c.f_platform_id AS platform_id, topic.topic_key
FROM tb_inspiration_channel c
JOIN tb_inspiration_platform p ON p.f_id = c.f_platform_id AND p.f_deleted = 0 AND p.f_catalog_visible
-- LEFT JOIN 保留仅可在全局搜索找到的频道；内部标记不会成为分类名称。
LEFT JOIN v_inspiration_discovery_topic topic ON NOT p.f_nsfw
    AND topic.topic_key = COALESCE(c.f_meta_json->>'discoveryTopic',
        (SELECT candidate.topic_key
         FROM v_inspiration_discovery_topic candidate
         CROSS JOIN LATERAL (
             SELECT c.f_meta_json->>'discoveryReferenceTopic' = ANY(candidate.source_keys) AS has_reference,
                    (c.f_meta_json->'routeCategories') ?| candidate.source_keys AS has_route,
                    EXISTS (
                        SELECT 1 FROM tb_inspiration_industry_relation r
                        JOIN tb_inspiration_industry i ON i.f_id = r.f_industry_id
                        WHERE r.f_target_id = c.f_id AND r.f_target_type = 'channel'
                          AND r.f_workspace_id IS NULL AND r.f_deleted = 0
                          AND i.f_classification_scope = 'source' AND i.f_visible
                          AND i.f_lifecycle_status = 'active' AND i.f_deleted = 0
                          AND i.f_industry_key = ANY(candidate.source_keys)
                    ) AS has_source
         ) evidence
         WHERE evidence.has_reference OR evidence.has_route OR evidence.has_source
         ORDER BY evidence.has_reference DESC NULLS LAST, evidence.has_route DESC NULLS LAST,
                  candidate.sort_order
         LIMIT 1))
WHERE c.f_source_scope = 'system' AND c.f_workspace_id IS NULL AND c.f_deleted = 0;


DROP TABLE IF EXISTS tb_inspiration_user_item_state;
-- 个人阅读状态。NULL 沿用历史频道游标，仅保存用户实际操作过的条目。
CREATE TABLE tb_inspiration_user_item_state (
    f_workspace_id bigint NOT NULL,
    f_user_id bigint NOT NULL,
    f_channel_id bigint NOT NULL,
    f_item_id bigint NOT NULL,
    f_unread boolean,
    f_starred boolean NOT NULL DEFAULT false,
    f_read_later boolean NOT NULL DEFAULT false,
    f_title text,
    f_source_url text,
    f_channel_name text,
    f_feed_time timestamp without time zone,
    f_inspiration_type varchar(32),
    f_note varchar(1000) NOT NULL DEFAULT '',
    PRIMARY KEY (f_workspace_id, f_user_id, f_channel_id, f_item_id)
);
COMMENT ON TABLE tb_inspiration_user_item_state IS '个人逐条阅读状态及星标、稍后读的最小来源快照';
CREATE INDEX IF NOT EXISTS idx_inspiration_item_state_saved
    ON tb_inspiration_user_item_state (f_workspace_id, f_user_id, f_feed_time DESC, f_item_id DESC)
    WHERE f_starred OR f_read_later OR f_note <> '';
CREATE INDEX IF NOT EXISTS idx_inspiration_item_state_item ON tb_inspiration_user_item_state (f_item_id);

COMMIT;
