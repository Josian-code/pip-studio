package com.pip.studio.module.inspiration.service.ops;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.model.dto.InspirationConfigFieldDTO;

import java.util.List;
import java.util.Map;

/**
 * 已接入运行链路的运营参数。算法和安全不变量不提供假配置开关。
 */
public final class InspirationConfigPolicy {
    /** 系统配置固定顺序；不包含渠道私有配方或历史档案。 */
    public static final List<String> TYPES = List.of(
            "collection", "subscription", "reading", "expansion", "heat", "industry", "retention", "dedup", "quality");
    /** 每轮故障最多允许八次自愈，之后交给运营。 */
    private static final int MAX_RECOVERY_ATTEMPTS = 8;
    /** 字段边界及默认值唯一来源。 */
    private static final Map<String, List<InspirationConfigFieldDTO>> FIELDS = Map.of(
            "collection", List.of(
                    field("scheduledEnabled", "自动采集", "自动采集", "自动检查并采集到期渠道。关闭后不再发起定时采集，已运行任务和管理员手动操作不受影响。", true, 0, 0),
                    field("scanIntervalSeconds", "自动采集", "到期扫描间隔（秒）", "每隔多久检查哪些渠道需要更新，不是每个渠道的采集频率。越小发现越及时，也会增加数据库查询。", 2, 2, 300),
                    field("channelRecovery.retryDelaysSeconds", "故障自愈", "逐次重试间隔（秒）", "渠道发生可重试故障后，每次等待多久再尝试。全部失败后交给运营一键修复，修复仍失败再交给 IT；永久错误直接人工处理。", List.of(60, 300, 900, 3600), 1, 86400),
                    field("adminBatchGovernance.maxTargets", "后台批量操作", "单次渠道上限", "一次批量操作最多处理多少个渠道，防止一次误操作影响过大。只影响新提交的批量任务。", 500, 1, 2000),
                    field("adminBatchGovernance.previewTtlSeconds", "后台批量操作", "确认有效期（秒）", "批量操作预览后可确认执行的时间。过期需要重新预览，以免按过时的渠道状态执行。", 600, 60, 3600),
                    field("adminBatchGovernance.chunkSize", "后台批量操作", "每组处理渠道数", "批量操作分组处理，每组完成后更新进度。不能超过单次渠道上限；每组内同时处理的数量受下方上限控制。", 50, 1, 500),
                    field("adminBatchGovernance.maxConcurrency", "后台批量操作", "同时处理渠道数", "一次批量操作最多同时处理多少个渠道。调大通常更快，但会增加服务和上游来源的负载。", 4, 1, 8),
                    field("adminBatchGovernance.objectTimeoutSeconds", "后台批量操作", "单渠道超时（秒）", "批量任务处理一个渠道允许等待的最长时间。超时记为失败，避免一个渠道拖住整个任务。", 30, 5, 300),
                    field("adminBatchGovernance.jobTimeoutSeconds", "后台批量操作", "整批处理时限（秒）", "一次批量操作允许运行的最长时间。到期停止继续处理，不撤销已经成功的渠道操作。", 3600, 300, 86400),
                    field("adminBatchGovernance.maxRetries", "后台批量操作", "最大尝试次数", "批量任务最多允许尝试执行多少次，包含第一次执行。与渠道故障后的定时自愈次数不同。", 2, 1, 5)),
            "subscription", List.of(
                    field("userSourceCreationEnabled", "新增来源", "允许用户新增渠道", "前台新增总开关。关闭后不能通过 RSS 地址、参数模板、网页转换或 OPML 新增来源；已有订阅的阅读、更新、个人设置，以及订阅目录中已有的渠道和管理员工具不受影响。", true, 0, 0),
                    field("opmlImportEnabled", "批量导入", "允许用户 OPML 导入", "允许前台批量导入订阅。仍受新增总开关约束；关闭后拒绝新预览和提交，排队及执行中的导入在下一项停止新增，已导入内容保留。OPML 导出不受影响。", true, 0, 0),
                    field("defaultRefreshIntervalSeconds", "新增来源", "新来源采集间隔（秒）", "新建 RSS 和网页来源默认多久更新一次，例如 1800 秒为 30 分钟。已有渠道及模板专属频率不会被修改。", 1800, 60, 86400),
                    field("workspaceHtmlToRssEnabled", "新增来源", "允许用户网页转 RSS", "允许前台用户把普通网页转换为订阅源。关闭后禁止新增和预览，已有订阅与管理员工具不受影响。", true, 0, 0),
                    field("viewedSourcePriorityEnabled", "订阅更新", "优先更新正在阅读的订阅", "用户打开已订阅渠道时，短时间内优先安排它更新。关闭后不再新增阅读提速安排，已有安排自然到期；普通定时采集、手动刷新和已保存内容不受影响。", true, 0, 0),
                    field("opmlMaxFeeds", "批量导入", "单次 OPML 来源上限", "一次 OPML 文件导入最多包含多少个来源。预览和提交都会检查，调小可控制单次导入规模。", 5000, 1, 5000)),
            "reading", List.of(
                    field("listCacheSeconds", "缓存", "热榜列表缓存（秒）", "热榜列表查询结果可复用多久。越短越快看到新数据，越长越省查询资源；不改变渠道采集频率。", 300, 5, 1800),
                    field("detailCacheSeconds", "缓存", "热点详情缓存（秒）", "热点详情查询结果可复用多久。越短更新越及时；已经生成的缓存仍按原时间到期。", 600, 5, 3600),
                    field("articleCacheSeconds", "缓存", "原文成功缓存（秒）", "成功读取的原文可复用多久，减少重复访问来源网站。新缓存使用此值，已有缓存不立即清除。", 1800, 30, 86400),
                    field("articleFailureCacheSeconds", "缓存", "原文失败缓存（秒）", "原文读取失败后多久再允许重新抓取，避免连续访问故障网站。调小可更早重试，也会增加请求。", 300, 5, 1800),
                    field("articlePreviewMinuteLimit", "访问额度", "每用户每分钟原文请求上限", "限制单个用户短时间内的原文读取请求，防止连续大量抓取。不能超过每小时上限。", 10, 1, 120),
                    field("articlePreviewHourLimit", "访问额度", "每用户每小时原文请求上限", "限制单个用户一小时内的原文读取请求总量，用于控制长期访问压力；不限制普通列表浏览。", 100, 1, 2000),
                    field("workspaceRefreshCooldownSeconds", "访问额度", "工作区刷新冷却（秒）", "同一工作区两次手动刷新请求之间的最短等待时间。用于避免成员反复触发刷新。", 60, 1, 600),
                    field("channelRefreshCooldownSeconds", "访问额度", "工作区单渠道刷新冷却（秒）", "同一工作区内，成员再次手动刷新同一个渠道前要等待多久。管理员在管理台的手动采集不受此限制。", 30, 1, 600)),
            "expansion", List.of(
                    field("cooldownSeconds", "生成额度", "同一用户再次发散冷却（秒）", "同一用户在同一工作区，对同一个热点再次生成 AI 选题前要等待多久，避免重复生成和消耗额度。不同成员不共用此冷却；已开始的冷却不因保存新配置而改变。", 300, 1, 3600),
                    field("workspaceActiveLimit", "生成额度", "工作区同时发散上限", "一个工作区最多同时运行多少个 AI 选题发散任务。降低后不取消已有任务，只限制新任务。", 3, 1, 10)),
            "heat", List.of(
                    field("recalculationBatchSize", "热度更新", "每轮更新热点上限", "后台每轮最多重新计算多少条热点的热度分，用于跟进掉榜、来源变化和权重调整。影响前台热度与排序的更新速度，不是榜单条数，也不改变评分公式。", 500, 50, 2000)),
            "industry", List.of(
                    field("autoClassificationEnabled", "内容行业标签", "自动识别内容行业", "根据标题和摘要为采集内容标注科技、财经等行业，供前台热榜的行业筛选与内容标签使用。关闭后新批次不再自动分类，已有标签和人工分类保留；不改变订阅目录或文章、视频等内容类型。", true, 0, 0),
                    field("minimumAutoConfidencePercent", "内容行业标签", "自动识别最低可信度（%）", "分类结果达到此门槛才自动写入。0 表示接受全部规则结果；80 可过滤仅在摘要中命中的弱结果；100 会拒绝当前所有自动结果。这是关键词规则分，不是准确率保证，也不改变行业目录。", 0, 0, 100)),
            "retention", List.of(
                    field("channelItemDays", "内容数据", "渠道内容保留（天）", "新采集或再次采集到的渠道内容保留多久。旧内容的到期时间不追改，用户引用快照和选题资产不清理。", 7, 1, 7),
                    field("publicHotspotDays", "内容数据", "过期公共热点保留（天）", "清理已过期或已抑制且超过保留期限的公共热点。前台阅读窗口最多七天，用户选题资产不受影响。", 7, 1, 7),
                    field("rawObservationDays", "运行记录", "观测历史保留（天）", "用于查看历史排名和采集条目变化的记录保留多久。时间越长越便于追查，但占用更多存储。", 7, 7, 90),
                    field("collectRecordDays", "运行记录", "采集记录保留（天）", "采集成功、失败和耗时记录保留多久。不能短于观测历史和失败证据，以免诊断记录失去所属批次。", 7, 7, 90),
                    field("failureEvidenceDays", "运行记录", "失败证据保留（天）", "控制新证据的可读取期限，以及每小时按失败记录时间清理证据的范围。缩短后，下轮清理可能提前删除旧证据；延长不能恢复已过期或已删除的证据。不能超过采集记录期限。", 1, 1, 7)),
            "dedup", List.of(),
            "quality", List.of()
    );

    private InspirationConfigPolicy() {
    }

    /** 返回已实现的字段定义；未知配置类型明确拒绝。 */
    public static List<InspirationConfigFieldDTO> fields(String type) {
        List<InspirationConfigFieldDTO> fields = type == null ? null : FIELDS.get(type);
        if (fields == null) throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "不支持的系统配置类型");
        return fields;
    }

    /** 返回产品名称，不沿用可能已经过期的种子说明。 */
    public static String title(String type) {
        return switch (type) {
            case "collection" -> "采集与自愈";
            case "subscription" -> "RSS 订阅";
            case "reading" -> "阅读与访问";
            case "expansion" -> "AI 选题发散";
            case "heat" -> "热榜更新";
            case "industry" -> "内容行业识别";
            case "retention" -> "数据保留";
            case "dedup" -> "内容去重";
            case "quality" -> "质量判定";
            default -> throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        };
    }

    /** 返回真实生效边界，固定规则只读，不伪装成可调参数。 */
    public static String scope(String type) {
        return switch (type) {
            case "collection" -> "下一轮扫描及新建批量任务生效；关闭自动采集不取消已有任务，也不限制管理员手动操作。重试耗尽交给运营，一键修复失败转 IT；永久错误直接人工处理。";
            case "subscription" -> "新增总开关控制前台地址、模板、网页和 OPML 新增，不影响已有订阅、目录渠道订阅或管理员工具。导入执行逐项复查开关。采集间隔仅用于新来源；阅读提速不改变普通定时采集。";
            case "reading" -> "新请求和新缓存写入生效；已存在缓存及冷却计数按原有效期到期。刷新读取后端事实，不把列表刷新变为全渠道采集。";
            case "expansion" -> "新发散请求生效，已有任务继续执行；模型、Prompt 和计费沿用原业务链路。";
            case "heat" -> "控制前台热榜热度分的后台更新量，不是评分公式编辑器。下一轮重算生效；评分使用现有统一算法，平台和渠道权重在对应管理页维护。";
            case "industry" -> "为前台热榜行业筛选和内容行业标签提供分类结果，不是订阅目录分类，也不是文章、视频等内容类型。开关和门槛在下一批采集分类时生效，不清空已有标签、不覆盖人工分类，不批量重写历史。";
            case "retention" -> "每小时清理。渠道期限写入新采集及再次出现的内容，历史到期时间不追改；公共热点只清理过期或已抑制事实。阅读窗口最多七天，用户引用快照和选题资产不在清理范围。";
            case "dedup" -> "渠道内按外部标识和规范 URL 幂等；只有热榜进入跨渠道聚合，当前按规范 URL、无 URL 时按规范标题精确指纹归并。未启用相似度合并。";
            case "quality" -> "质量分按有效条目比例计算，空结果、缺失时间及媒体证据单独记录。缺少发布时间不丢弃合法 Feed；失败升级使用采集与自愈策略，不再使用档案里的旧失败次数。";
            default -> throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        };
    }

    /** 从已保存配置投影出真正消费的值；缺失或非法旧值使用有界默认值。 */
    public static ObjectNode effective(String type, JsonNode stored) {
        ObjectNode result = JsonPayloads.objectNode();
        for (InspirationConfigFieldDTO field : fields(type)) {
            JsonNode value = at(stored, field.path());
            put(result, field.path(), valid(field, value) ? value : field.defaultValue());
        }
        if ("collection".equals(type)) {
            capLower(result, "adminBatchGovernance.chunkSize", "adminBatchGovernance.maxTargets");
            capLower(result, "adminBatchGovernance.objectTimeoutSeconds", "adminBatchGovernance.jobTimeoutSeconds");
        }
        if ("reading".equals(type)) capLower(result, "articlePreviewMinuteLimit", "articlePreviewHourLimit");
        if ("retention".equals(type)) {
            capLower(result, "rawObservationDays", "collectRecordDays");
            capLower(result, "failureEvidenceDays", "collectRecordDays");
        }
        return result;
    }

    /** 校验完整分组表单：拒绝未知字段、字符串数字、空值和跨字段矛盾。 */
    public static ObjectNode validate(String type, JsonNode input) {
        if (input == null || !input.isObject() || fields(type).isEmpty()) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "该策略不支持修改或表单无效");
        }
        ObjectNode expected = JsonPayloads.objectNode();
        for (InspirationConfigFieldDTO field : fields(type)) {
            JsonNode value = at(input, field.path());
            if (!valid(field, value)) {
                throw new BusinessException(Code.INSP_INVALID_ARGUMENT, field.label() + "超出允许范围或格式不正确");
            }
            put(expected, field.path(), value);
        }
        if (!expected.equals(input)) throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "存在不支持的配置字段");
        if ("collection".equals(type)) {
            requireOrdered(input, "adminBatchGovernance.chunkSize", "adminBatchGovernance.maxTargets", "分片大小不能超过单次渠道上限");
            requireOrdered(input, "adminBatchGovernance.objectTimeoutSeconds", "adminBatchGovernance.jobTimeoutSeconds", "单渠道超时不能超过任务超时");
        }
        if ("reading".equals(type)) requireOrdered(input, "articlePreviewMinuteLimit", "articlePreviewHourLimit", "每分钟额度不能超过每小时额度");
        if ("retention".equals(type)) {
            requireOrdered(input, "rawObservationDays", "collectRecordDays", "采集记录保留不能短于观测历史");
            requireOrdered(input, "failureEvidenceDays", "collectRecordDays", "失败证据保留不能长于采集记录");
        }
        return expected;
    }

    /** 读取受控字段路径。 */
    public static JsonNode at(JsonNode root, String path) {
        return root == null ? com.fasterxml.jackson.databind.node.MissingNode.getInstance()
                : root.at("/" + path.replace('.', '/'));
    }

    /** 按字段定义更新 JSON，不覆盖同组中不参与编辑的历史算法证据。 */
    public static void put(ObjectNode root, String path, JsonNode value) {
        String[] keys = path.split("\\.");
        ObjectNode target = root;
        for (int index = 0; index < keys.length - 1; index++) {
            JsonNode child = target.path(keys[index]);
            target = child instanceof ObjectNode object ? object : target.putObject(keys[index]);
        }
        target.set(keys[keys.length - 1], value.deepCopy());
    }

    private static boolean valid(InspirationConfigFieldDTO field, JsonNode value) {
        if ("boolean".equals(field.type())) return value.isBoolean();
        if ("integer".equals(field.type())) return integer(field, value);
        if (!value.isArray() || value.isEmpty() || value.size() > MAX_RECOVERY_ATTEMPTS) return false;
        long previous = 0;
        for (JsonNode entry : value) {
            if (!integer(field, entry) || entry.asLong() < previous) return false;
            previous = entry.asLong();
        }
        return true;
    }

    private static boolean integer(InspirationConfigFieldDTO field, JsonNode value) {
        return value.isIntegralNumber() && value.canConvertToInt()
                && value.asInt() >= field.min() && value.asInt() <= field.max();
    }

    private static void requireOrdered(JsonNode node, String lower, String upper, String message) {
        if (at(node, lower).asInt() > at(node, upper).asInt()) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, message);
        }
    }

    private static void capLower(ObjectNode node, String lower, String upper) {
        if (at(node, lower).asInt() > at(node, upper).asInt()) put(node, lower, at(node, upper));
    }

    private static InspirationConfigFieldDTO field(String path, String group, String label, String description, Object value, int min, int max) {
        return new InspirationConfigFieldDTO(path, group, label, description,
                value instanceof Boolean ? "boolean" : value instanceof List<?> ? "integerList" : "integer",
                JsonPayloads.toJsonNode(value), min, max);
    }
}
