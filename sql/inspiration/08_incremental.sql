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

-- 并发建立覆盖已删除关系的清理索引；必须在事务块外执行，不重建业务表。
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_tb_inspiration_industry_relation_retention
    ON tb_inspiration_industry_relation (f_target_type, f_target_id, f_match_type);
COMMENT ON INDEX idx_tb_inspiration_industry_relation_retention IS '保留清理按目标检查人工分类及删除自动关系，覆盖已逻辑删除记录';
