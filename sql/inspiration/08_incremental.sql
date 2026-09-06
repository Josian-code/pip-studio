-- Existing databases only. Do not rerun the destructive 01_schema.sql to add these fields.
BEGIN;
SET LOCAL lock_timeout = '5s';
ALTER TABLE tb_inspiration_user_follow
    ADD COLUMN IF NOT EXISTS f_custom_title varchar(255) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS f_category varchar(1024) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS f_is_private boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS f_hide_from_timeline boolean NOT NULL DEFAULT false;
COMMENT ON COLUMN tb_inspiration_user_follow.f_custom_title IS '个人订阅别名，不修改共享渠道名称';
COMMENT ON COLUMN tb_inspiration_user_follow.f_category IS '个人订阅目录路径，OPML 层级以 / 分隔';
COMMENT ON COLUMN tb_inspiration_user_follow.f_is_private IS '个人订阅隐私偏好，关注关系始终按 Workspace 和用户隔离';
COMMENT ON COLUMN tb_inspiration_user_follow.f_hide_from_timeline IS '不在聚合订阅时间线展示，仍可直接阅读此渠道';
COMMIT;
