-- Pip Studio ai initialization data.
-- Module: 模型配置模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

INSERT INTO tb_workspace_model_profile (
    f_id, f_workspace_id, f_profile_id, f_profile_type, f_profile_name,
    f_provider, f_base_url, f_model, f_api_key, f_api_secret,
    f_is_active, f_is_strategy, f_is_executor, f_status, f_meta_json,
    f_create_user_id, f_update_user_id
)
SELECT
    1101000000000301,
    1101000000000101,
    'demo-text',
    'llm',
    '默认文本模型占位',
    'openai',
    'https://api.example.invalid/v1',
    'gpt-placeholder',
    'env:PIP_STUDIO_DEMO_TEXT_MODEL_KEY',
    '',
    true,
    true,
    true,
    'active',
    '{"seed":"module-baseline","placeholder":true}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (
    SELECT 1 FROM tb_workspace_model_profile
    WHERE f_workspace_id = 1101000000000101 AND f_profile_type = 'llm' AND f_profile_id = 'demo-text'
);


INSERT INTO tb_workspace_model_profile (
    f_id, f_workspace_id, f_profile_id, f_profile_type, f_profile_name,
    f_provider, f_base_url, f_model, f_api_key, f_api_secret,
    f_is_active, f_is_strategy, f_is_executor, f_status, f_meta_json,
    f_create_user_id, f_update_user_id
)
SELECT
    1101000000000302,
    1101000000000101,
    'demo-image',
    'image',
    '默认图片模型占位',
    'openai',
    'https://api.example.invalid/v1',
    'image-placeholder',
    'env:PIP_STUDIO_DEMO_IMAGE_MODEL_KEY',
    'env:PIP_STUDIO_DEMO_IMAGE_MODEL_SECRET',
    true,
    false,
    false,
    'active',
    '{"seed":"module-baseline","placeholder":true}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (
    SELECT 1 FROM tb_workspace_model_profile
    WHERE f_workspace_id = 1101000000000101 AND f_profile_type = 'image' AND f_profile_id = 'demo-image'
);


COMMIT;
