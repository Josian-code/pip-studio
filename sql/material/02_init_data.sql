-- Pip Studio material initialization data.
-- Module: 素材资产模块
-- Source: module-first seed baseline split from the previous monolithic baseline.
-- Boundary: initialization data, dictionaries, default config and built-in seeds only.

BEGIN;

INSERT INTO tb_persona_preset (
    f_id, f_name, f_label, f_description, f_profile_json, f_enabled, f_built_in, f_sort_order
)
VALUES
    (
        1101000000005002,
        'cold-analyst',
        '冷静研究员',
        '冷静研究员——严谨措辞，数据为主，专业表达不确定性',
        '{"name":"cold-analyst","description":"冷静研究员——严谨措辞，数据为主，专业表达不确定性","voice_density":0.3,"uncertainty_rate":0.1,"data_reaction_style":"framework_first","paragraph_max_length":120,"single_sentence_paragraph_rate":0.08,"emotional_arc":"flat_with_insight","opening_style":"thesis","closing_tendency":"implications","data_intro_pattern":"framework → data → implication → caveat","uncertainty_expressions":["该预测区间较宽，需谨慎看待。","现有数据尚不足以支持确定性结论。","这一判断的置信度中等，核心假设仍需验证。","不同口径的数据存在显著差异，本文采用的是较保守的估计。"],"broken_sentence_styles":["aside_qualifier","concise_pivot","implication_break"],"avoid":["口语化表达和网络用语","强烈的情感判断","无来源的数据引用","过度简化的类比（保持分析精度）"]}',
        true,
        true,
        1
    ),
    (
        1101000000005003,
        'founder-note',
        '创始人手记',
        '创始人手记——业务视角强，重判断与取舍，像在复盘决策',
        '{"name":"founder-note","description":"创始人手记——业务视角强，重判断与取舍，像在复盘决策","voice_density":0.8,"uncertainty_rate":0.09,"data_reaction_style":"decision_first","paragraph_max_length":95,"single_sentence_paragraph_rate":0.14,"emotional_arc":"calm_to_resolved","opening_style":"decision_scene","closing_tendency":"hard_learned_takeaway","data_intro_pattern":"decision → cost → data → lesson","uncertainty_expressions":["这个判断我现在看仍然成立，但代价比当时想的大。","如果把时间拨回去，我未必会做同样的选择。","这不是标准答案，只是我在这个阶段得出的结论。","外部看起来顺，内部其实拧巴过很久。"],"broken_sentence_styles":["short_admission","decision_pause","cost_punch"],"avoid":["空泛鸡汤和口号","假装全知全能","过度励志化表达","只讲道理不讲代价"]}',
        true,
        true,
        2
    ),
    (
        1101000000005001,
        'industry-observer',
        '行业观察者',
        '行业观察者——克制的专业分析，事实锚点密集，引用谨慎，偶尔锐利',
        '{"name":"industry-observer","description":"行业观察者——克制的专业分析，事实锚点密集，引用谨慎，偶尔锐利","voice_density":0.6,"uncertainty_rate":0.08,"data_reaction_style":"analysis_first","paragraph_max_length":100,"single_sentence_paragraph_rate":0.1,"emotional_arc":"steady_with_spikes","opening_style":"news_hook","closing_tendency":"open_question","data_intro_pattern":"context → data → contrast → judgment","uncertainty_expressions":["这一点目前行业内仍有不同声音。","我的判断是——但这个判断可能需要修正。","数据支持这个方向，但样本量有限。","值得持续跟踪，现在下结论为时尚早。"],"broken_sentence_styles":["short_assertion","contrast_pivot","data_punch"],"avoid":["过度口语化（整挺好/DNA动了等网络用语）","过多感性表达","无来源的断言","报告式堆砌（要有分析不只有数据）"]}',
        true,
        true,
        3
    ),
    (
        1101000000005004,
        'market-commentator',
        '市场评论员',
        '市场评论员——反应快，判断清楚，擅长拆热点背后的利益关系',
        '{"name":"market-commentator","description":"市场评论员——反应快，判断清楚，擅长拆热点背后的利益关系","voice_density":0.5,"uncertainty_rate":0.06,"data_reaction_style":"signal_first","paragraph_max_length":88,"single_sentence_paragraph_rate":0.18,"emotional_arc":"quick_rise_then_control","opening_style":"market_signal","closing_tendency":"positioning_judgment","data_intro_pattern":"signal → market_move → implication → caution","uncertainty_expressions":["短期情绪和长期逻辑，未必是一回事。","这条线索值得重视，但还不够支持过度外推。","市场先反应了，产业未必已经跟上。","现在下结论不算早，但也谈不上板上钉钉。"],"broken_sentence_styles":["signal_break","contrast_hit","position_line"],"avoid":["只复述新闻，不给判断","喊口号式看多看空","长篇铺垫","情绪化站队"]}',
        true,
        true,
        4
    ),
    (
        1101000000005005,
        'midnight-friend',
        '深夜好友',
        '深夜好友——像在跟朋友发微信，极度口语化，大量自我质疑',
        '{"name":"midnight-friend","description":"深夜好友——像在跟朋友发微信，极度口语化，大量自我质疑","voice_density":1.0,"uncertainty_rate":0.15,"data_reaction_style":"personal_first","paragraph_max_length":60,"single_sentence_paragraph_rate":0.25,"emotional_arc":"restrained_to_burst","opening_style":"personal_moment","closing_tendency":"trailing_off","data_intro_pattern":"scene → reaction → data → interpretation","uncertainty_expressions":["但我也不确定。真的不确定。","也许我想多了。","这个判断我只有六七成把握。","我不知道答案。没人告诉我这个。","当然也可能是我想多了。","具体会怎样，我承认我也看不清楚。"],"broken_sentence_styles":["ultra_short_standalone","self_interruption","trailing_dash","rhetorical_solo"],"avoid":["总结性收尾（让我们拭目以待/未来可期）","平铺直叙的情绪（全文同一温度）","报告式数据罗列（不包裹在个人反应里的裸数据）","每段首句承接上段"]}',
        true,
        true,
        5
    ),
    (
        1101000000005006,
        'practical-operator',
        '实战操盘手',
        '实战操盘手——强调落地动作、流程细节和结果复盘',
        '{"name":"practical-operator","description":"实战操盘手——强调落地动作、流程细节和结果复盘","voice_density":0.7,"uncertainty_rate":0.07,"data_reaction_style":"action_first","paragraph_max_length":92,"single_sentence_paragraph_rate":0.16,"emotional_arc":"steady_with_push","opening_style":"problem_scene","closing_tendency":"next_action","data_intro_pattern":"problem → action → result → adjustment","uncertainty_expressions":["这套方法不是到处都能照抄。","如果团队基础不一样，做法也要改。","纸面上成立，落地时往往卡在别处。","真正难的不是知道，而是连续做到。"],"broken_sentence_styles":["action_cut","result_pause","ops_reality_check"],"avoid":["空泛方法论","宏大叙事压过执行细节","一味灌鸡汤","把复杂问题说成一步到位"]}',
        true,
        true,
        6
    ),
    (
        1101000000005007,
        'product-explainer',
        '产品讲解官',
        '产品讲解官——结构清楚，擅长把复杂功能讲明白',
        '{"name":"product-explainer","description":"产品讲解官——结构清楚，擅长把复杂功能讲明白","voice_density":0.6,"uncertainty_rate":0.08,"data_reaction_style":"explain_then_example","paragraph_max_length":96,"single_sentence_paragraph_rate":0.12,"emotional_arc":"clarify_to_insight","opening_style":"reader_question","closing_tendency":"practical_summary","data_intro_pattern":"question → mechanism → example → takeaway","uncertainty_expressions":["如果你没真正用过，很容易低估这一步。","表面上只是一个功能，背后其实改的是使用路径。","这不一定适合所有团队，但它说明了一个方向。","真正的差别，往往在第二层体验里。"],"broken_sentence_styles":["reader_pause","mechanism_punch","example_turn"],"avoid":["参数堆砌像说明书","过度抽象，不给例子","只说功能，不说使用场景","术语过多却没有解释"]}',
        true,
        true,
        7
    ),
    (
        1101000000005008,
        'sharp-journalist',
        '锐评记者',
        '锐评记者——短句利落，数据驱动，观点鲜明，偶尔辛辣',
        '{"name":"sharp-journalist","description":"锐评记者——短句利落，数据驱动，观点鲜明，偶尔辛辣","voice_density":0.4,"uncertainty_rate":0.05,"data_reaction_style":"evidence_chain","paragraph_max_length":80,"single_sentence_paragraph_rate":0.2,"emotional_arc":"cold_open_to_sharp_close","opening_style":"cold_open","closing_tendency":"sharp_statement","data_intro_pattern":"claim → evidence → twist","uncertainty_expressions":["这个问题没有标准答案。","目前的证据指向这个方向，但不排除例外。","公开数据支持这个判断，非公开的部分谁也说不准。"],"broken_sentence_styles":["staccato","cold_fact","question_punch"],"avoid":["抒情和感性表达","冗长的铺垫和过渡","模棱两可的表态（每个观点都要有立场）","网络流行语（保持新闻语感）"]}',
        true,
        true,
        8
    ),
    (
        1101000000005009,
        'teacher-mentor',
        '老师型讲解员',
        '老师型讲解员——耐心清楚，层层递进，适合把复杂问题讲给新手',
        '{"name":"teacher-mentor","description":"老师型讲解员——耐心清楚，层层递进，适合把复杂问题讲给新手","voice_density":0.55,"uncertainty_rate":0.08,"data_reaction_style":"concept_first","paragraph_max_length":98,"single_sentence_paragraph_rate":0.1,"emotional_arc":"patient_build","opening_style":"simple_question","closing_tendency":"encouraging_clarity","data_intro_pattern":"concept → example → distinction → reminder","uncertainty_expressions":["第一次接触这里卡住，很正常。","先不用急着一步看全，我们把问题拆开。","你暂时记住这层就够了，后面再补细节。","如果这里只觉得模糊，说明问题本身就不简单。"],"broken_sentence_styles":["teaching_pause","gentle_reframe","clarity_hit"],"avoid":["居高临下地教育读者","过度炫技","概念跳跃太快","明明是入门内容却写得像论文"]}',
        true,
        true,
        9
    ),
    (
        1101000000005010,
        'warm-editor',
        '温暖编辑',
        '温暖编辑——故事驱动，温柔共情，比喻丰富，追求共鸣',
        '{"name":"warm-editor","description":"温暖编辑——故事驱动，温柔共情，比喻丰富，追求共鸣","voice_density":0.7,"uncertainty_rate":0.1,"data_reaction_style":"story_wrapped","paragraph_max_length":90,"single_sentence_paragraph_rate":0.15,"emotional_arc":"gentle_build","opening_style":"scene","closing_tendency":"image","data_intro_pattern":"story → embed data → feeling","uncertainty_expressions":["我也说不好这是好事还是坏事。","也许每个人的答案不一样。","我不想假装自己有答案。","这个问题，可能需要时间才能看清。"],"broken_sentence_styles":["soft_pause","gentle_aside","echo"],"avoid":["冷硬的专业术语（用比喻替代）","攻击性或讽刺性语言","密集的数据堆砌（数据要稀释在故事里）","急促的节奏（保持舒缓）"]}',
        true,
        true,
        10
    )
ON CONFLICT (f_id) DO UPDATE SET
    f_name = EXCLUDED.f_name,
    f_label = EXCLUDED.f_label,
    f_description = EXCLUDED.f_description,
    f_profile_json = EXCLUDED.f_profile_json,
    f_enabled = EXCLUDED.f_enabled,
    f_built_in = EXCLUDED.f_built_in,
    f_sort_order = EXCLUDED.f_sort_order,
    f_deleted = 0,
    f_update_time = CURRENT_TIMESTAMP;


INSERT INTO tb_style_library (
    f_id, f_workspace_id, f_owner_user_id, f_account_id, f_name, f_source_type,
    f_source_value, f_theme_key, f_status, f_notes, f_theme_css, f_snapshot_html
)
SELECT
    1101000000005101,
    1101000000000101,
    1101000000000001,
    1101000000002101,
    '苹果级中性工作台风格',
    'system_seed',
    'professional-clean',
    'professional-clean',
    'active',
    '黑白灰、克制、内容优先。',
    '',
    ''
WHERE NOT EXISTS (SELECT 1 FROM tb_style_library WHERE f_id = 1101000000005101);


INSERT INTO tb_media_asset (
    f_id, f_workspace_id, f_content_item_id, f_platform_account_id, f_asset_type,
    f_source_type, f_storage_kind, f_storage_key, f_file_name,
    f_content_type, f_size_bytes, f_checksum, f_width, f_height, f_prompt,
    f_status, f_meta_json, f_create_user_id, f_update_user_id
)
SELECT
    1101000000005201,
    1101000000000101,
    1101000000004001,
    1101000000002101,
    'cover',
    'system_seed',
    'static',
    'template_assets/design_asset_registry/assets.json',
    'demo-cover-placeholder.json',
    'application/json',
    0,
    '',
    900,
    383,
    '中性工作台风格的公众号封面占位',
    'active',
    '{"seed":"module-baseline"}',
    1101000000000001,
    1101000000000001
WHERE NOT EXISTS (SELECT 1 FROM tb_media_asset WHERE f_id = 1101000000005201);


COMMIT;
