package com.pip.studio.module.inspiration.service.cache;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBucket;
import org.redisson.api.RLock;
import org.redisson.api.RKeys;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * 热点短缓存服务，集中处理 Redis JSON、查询 hash 和缓存构建锁。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HotspotCacheService {

    private static final String LIST_RANKING_CONTRACT_VERSION = "search-relevance-v7";

    private final ObjectMapper objectMapper;
    private final ObjectProvider<RedissonClient> redissonClientProvider;
    private final HotspotCacheTtlPolicy ttlPolicy;

    /**
     * 根据查询对象生成稳定 hash，Object 字段顺序不影响结果，数组顺序保留。
     *
     * @param query 查询对象
     * @return SHA-256 十六进制 hash
     */
    public String queryHash(Object query) {
        try {
            JsonNode normalized = sortObjectFields(objectMapper.valueToTree(query));
            String canonicalJson = objectMapper.writeValueAsString(normalized);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonicalJson.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                result.append(String.format("%02x", b));
            }
            return result.toString();
        } catch (Exception ex) {
            log.warn("生成热点查询 hash 失败", ex);
            return "";
        }
    }

    /**
     * 根据热点列表查询参数生成统一 list cache hash，供查询、刷新预热和缓存失效复用。
     *
     * @param form 热点列表查询参数
     * @return list cache hash，生成失败时返回 default
     */
    public String listQueryHash(HotspotListForm form) {
        HotspotListForm safeForm = form == null ? new HotspotListForm() : form;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("rankingContractVersion", LIST_RANKING_CONTRACT_VERSION);
        payload.put("limit", safeForm.getLimit());
        payload.put("offset", safeForm.getOffset());
        payload.put("channelId", safeForm.getChannelId());
        payload.put("channelKey", clean(safeForm.getChannelKey()));
        payload.put("platformId", safeForm.getPlatformId());
        payload.put("platformKey", clean(safeForm.getPlatformKey()));
        payload.put("industryKey", clean(safeForm.getIndustryKey()));
        payload.put("publishedStart", safeForm.getPublishedStart() == null ? "" : safeForm.getPublishedStart().toString());
        payload.put("publishedEnd", safeForm.getPublishedEnd() == null ? "" : safeForm.getPublishedEnd().toString());
        payload.put("region", clean(safeForm.getRegion()));
        payload.put("language", clean(safeForm.getLanguage()));
        payload.put("contentType", clean(safeForm.getContentType()));
        payload.put("keyword", normalizeSearchKeyword(safeForm.getKeyword()));
        String hash = queryHash(payload);
        return isBlank(hash) ? "default" : hash;
    }

    /**
     * 从 Redis 读取 JSON 并反序列化。Redis 不可用或内容异常时返回空。
     *
     * @param key  缓存 key
     * @param type 目标类型
     * @param <T>  目标类型
     * @return 解析后的对象
     */
    public <T> Optional<T> getJson(String key, Class<T> type) {
        RedissonClient client = redissonClientProvider.getIfAvailable();
        if (client == null || isBlank(key) || type == null) {
            return Optional.empty();
        }
        try {
            RBucket<String> bucket = client.getBucket(key);
            String payload = bucket.get();
            if (isBlank(payload)) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(payload, type));
        } catch (Exception ex) {
            log.debug("读取热点缓存失败，key={}", key, ex);
            return Optional.empty();
        }
    }

    /**
     * 写入 Redis JSON 短缓存。Redis 异常不影响主业务响应。
     *
     * @param key   缓存 key
     * @param value 缓存对象
     * @param ttl   过期时间
     */
    public void setJson(String key, Object value, Duration ttl) {
        RedissonClient client = redissonClientProvider.getIfAvailable();
        if (client == null || isBlank(key) || value == null) {
            return;
        }
        try {
            Duration safeTtl = ttl == null || ttl.isZero() || ttl.isNegative() ? ttlPolicy.defaultJsonTtl() : ttl;
            RBucket<String> bucket = client.getBucket(key);
            bucket.set(objectMapper.writeValueAsString(value), safeTtl.toSeconds(), TimeUnit.SECONDS);
        } catch (Exception ex) {
            log.debug("写入热点缓存失败，key={}", key, ex);
        }
    }

    /**
     * 尝试获取缓存构建锁，避免 Redis miss 时多个请求同时回源。
     *
     * @param key 锁 key
     * @param ttl 锁持有时间
     * @return 是否成功获取锁
     */
    public boolean tryBuildLock(String key, Duration ttl) {
        RedissonClient client = redissonClientProvider.getIfAvailable();
        if (client == null || isBlank(key)) {
            return false;
        }
        try {
            Duration safeTtl = ttl == null || ttl.isZero() || ttl.isNegative() ? ttlPolicy.cacheBuildLockTtl() : ttl;
            return client.getLock(key).tryLock(0L, safeTtl.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception ex) {
            log.debug("获取热点缓存构建锁失败，key={}", key, ex);
            return false;
        }
    }

    /**
     * 释放当前线程持有的缓存构建锁。
     *
     * @param key 锁 key
     */
    public void releaseBuildLock(String key) {
        RedissonClient client = redissonClientProvider.getIfAvailable();
        if (client == null || isBlank(key)) {
            return;
        }
        try {
            RLock lock = client.getLock(key);
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        } catch (Exception ex) {
            log.debug("释放热点缓存构建锁失败，key={}", key, ex);
        }
    }

    /**
     * 失效热点热度重算影响的列表和详情缓存，不触碰采集队列、锁、渠道实时缓存或 RSSHub 缓存。
     *
     * @return 删除的缓存 key 数量
     */
    public long invalidateHotspotViewCaches() {
        RedissonClient client = redissonClientProvider.getIfAvailable();
        if (client == null) {
            return 0L;
        }
        try {
            RKeys keys = client.getKeys();
            long listDeleted = keys.deleteByPattern(RedisConstant.HOTSPOT_LIST_CACHE + "*");
            long itemDeleted = keys.deleteByPattern(RedisConstant.HOTSPOT_ITEM_CACHE + "*");
            return listDeleted + itemDeleted;
        } catch (Exception ex) {
            log.debug("失效热点列表和详情缓存失败", ex);
            return 0L;
        }
    }

    /**
     * 失效平台或渠道主数据变更可能影响的前台目录、热点列表、详情和订阅发现预览缓存。
     *
     * <p>该操作只删除可重建短缓存，不触碰采集锁、原始响应缓存、Command/Job 或数据库事实。</p>
     *
     * @return 删除的缓存 key 数量
     */
    public long invalidateInspirationCatalogCaches() {
        RedissonClient client = redissonClientProvider.getIfAvailable();
        if (client == null) {
            return 0L;
        }
        try {
            RKeys keys = client.getKeys();
            long deleted = keys.deleteByPattern(RedisConstant.HOTSPOT_LIST_CACHE + "*");
            deleted += keys.deleteByPattern(RedisConstant.HOTSPOT_ITEM_CACHE + "*");
            deleted += keys.deleteByPattern(RedisConstant.INSPIRATION_DISCOVERY_PREVIEW + "*");
            deleted += keys.deleteByPattern(RedisConstant.INSPIRATION_ADMIN_CHANGE_PREVIEW + "*");
            return deleted;
        } catch (Exception ex) {
            log.warn("失效灵感平台和渠道目录缓存失败", ex);
            return 0L;
        }
    }

    private JsonNode sortObjectFields(JsonNode node) {
        if (node == null || node.isNull()) {
            return objectMapper.nullNode();
        }
        if (node.isObject()) {
            ObjectNode sorted = objectMapper.createObjectNode();
            List<String> fieldNames = new ArrayList<>();
            Iterator<String> iterator = node.fieldNames();
            while (iterator.hasNext()) {
                fieldNames.add(iterator.next());
            }
            fieldNames.sort(String::compareTo);
            for (String fieldName : fieldNames) {
                sorted.set(fieldName, sortObjectFields(node.get(fieldName)));
            }
            return sorted;
        }
        if (node.isArray()) {
            ArrayNode array = objectMapper.createArrayNode();
            for (JsonNode child : node) {
                array.add(sortObjectFields(child));
            }
            return array;
        }
        return node;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private String normalizeSearchKeyword(String keyword) {
        String normalized = Normalizer.normalize(clean(keyword), Normalizer.Form.NFKC);
        return normalized.replaceAll("\\s+", " ").trim();
    }
}
