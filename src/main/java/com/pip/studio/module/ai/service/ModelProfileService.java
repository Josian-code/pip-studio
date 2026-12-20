package com.pip.studio.module.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.SecretMaskUtils;
import com.pip.studio.module.ai.entity.TbWorkspaceModelProfile;
import com.pip.studio.module.ai.mapper.TbWorkspaceModelProfileMapper;
import com.pip.studio.module.ai.model.form.ImageModelProfileForm;
import com.pip.studio.module.ai.model.form.ModelProfileSaveForm;
import com.pip.studio.module.ai.model.form.TextModelProfileForm;
import com.pip.studio.module.ai.model.vo.ModelProfileItemVO;
import com.pip.studio.module.ai.model.vo.ModelProfileListVO;
import com.pip.studio.module.ai.model.vo.ModelProfileSaveVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 模型配置服务，负责 Workspace 内文本和图片模型 profile 保存。
 */
@Service
@RequiredArgsConstructor
public class ModelProfileService {

    /**
     * 文本模型配置类型。
     */
    private static final String PROFILE_TYPE_LLM = "llm";
    /**
     * 图片模型配置类型。
     */
    private static final String PROFILE_TYPE_IMAGE = "image";
    /**
     * active 状态。
     */
    private static final String STATUS_ACTIVE = "active";
    /**
     * 模型官网链接元数据字段。
     */
    private static final String META_WEBSITE_URL = "website_url";
    /**
     * 模型 API 格式元数据字段。
     */
    private static final String META_API_FORMAT = "api_format";

    private final WorkspaceContextService workspaceContextService;
    private final TbWorkspaceModelProfileMapper modelProfileMapper;

    /**
     * 保存模型配置。
     *
     * @param form   保存请求
     * @return 保存结果
     */
    @Transactional(rollbackFor = Exception.class)
    public ModelProfileSaveVO saveProfiles(ModelProfileSaveForm form) {
        if (form == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        WorkspaceRequestContext context = managementContext(form.getWorkspaceId());
        ObjectNode payload = formToPayload(form);
        ObjectNode current = profilesPayload(context.getWorkspaceId());
        preserveSubmittedMaskedSecrets(payload, current);

        ObjectNode normalized = normalizePayload(payload, current);
        replaceWorkspaceProfiles(context, normalized, context.getOperatorUserId());

        return ModelProfileSaveVO.builder()
                .ok(true)
                .activeLlmProfileId(ModelProfilePayloads.text(normalized.get("active_llm_profile_id")))
                .strategyLlmProfileId(ModelProfilePayloads.text(normalized.get("strategy_llm_profile_id")))
                .executorLlmProfileId(ModelProfilePayloads.text(normalized.get("executor_llm_profile_id")))
                .activeImageProfileId(ModelProfilePayloads.text(normalized.get("active_image_profile_id")))
                .build();
    }

    /**
     * 查询模型配置列表。
     *
     * @param workspaceId 工作空间 ID
     * @return 模型配置列表响应
     */
    public ModelProfileListVO listProfiles(Long workspaceId) {
        WorkspaceRequestContext context = workspaceContextService.resolveCurrent(workspaceId, "ai");
        ObjectNode normalized = profilesPayload(context.getWorkspaceId());
        return ModelProfileListVO.builder()
                .ok(true)
                .llmProfiles(toProfileItems(ModelProfilePayloads.arrayValue(normalized.get("llm_profiles")), false))
                .imageProfiles(toProfileItems(ModelProfilePayloads.arrayValue(normalized.get("image_profiles")), true))
                .activeLlmProfileId(ModelProfilePayloads.text(normalized.get("active_llm_profile_id")))
                .strategyLlmProfileId(ModelProfilePayloads.text(normalized.get("strategy_llm_profile_id")))
                .executorLlmProfileId(ModelProfilePayloads.text(normalized.get("executor_llm_profile_id")))
                .activeImageProfileId(ModelProfilePayloads.text(normalized.get("active_image_profile_id")))
                .build();
    }

    /**
     * 查询单个模型配置编辑详情。
     *
     * @param workspaceId 工作空间 ID
     * @param profileType 模型配置类型：llm 或 image
     * @param profileId   模型配置 ID
     * @return 带完整密钥的模型配置详情
     */
    public ModelProfileItemVO getProfileForEdit(Long workspaceId, String profileType, String profileId) {
        WorkspaceRequestContext context = managementContext(workspaceId);
        String type = ModelProfilePayloads.text(profileType).toLowerCase();
        if (!PROFILE_TYPE_LLM.equals(type) && !PROFILE_TYPE_IMAGE.equals(type)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        ObjectNode normalized = profilesPayload(context.getWorkspaceId());
        ArrayNode profiles = PROFILE_TYPE_IMAGE.equals(type)
                ? ModelProfilePayloads.arrayValue(normalized.get("image_profiles"))
                : ModelProfilePayloads.arrayValue(normalized.get("llm_profiles"));
        ObjectNode profile = findProfile(profiles, profileId);
        if (profile == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        return toProfileItem(profile, PROFILE_TYPE_IMAGE.equals(type), false);
    }

    /**
     * 按 Workspace 和角色解析文本模型配置。
     *
     * @param workspaceId 工作空间 ID
     * @param role        模型角色
     * @return 文本模型配置 payload
     */
    ObjectNode resolveTextProfilePayload(Long workspaceId, String role) {
        ObjectNode normalized = profilesPayload(workspaceId);
        ArrayNode savedProfiles = ModelProfilePayloads.arrayValue(normalized.get("llm_profiles"));
        String roleValue = ModelProfilePayloads.text(role).toLowerCase();
        if (TextModelRuntimeService.ROLE_STRATEGY.equals(roleValue)) {
            return copyTextOrFallback(savedProfiles, ModelProfilePayloads.text(normalized.get("strategy_llm_profile_id")));
        }
        if (TextModelRuntimeService.ROLE_ACTIVE.equals(roleValue)) {
            return copyTextOrFallback(savedProfiles, ModelProfilePayloads.text(normalized.get("active_llm_profile_id")));
        }
        return copyTextOrFallback(savedProfiles, ModelProfilePayloads.text(normalized.get("executor_llm_profile_id")));
    }

    /** 精确读取已确认的配置版本；在同一行读取后使用该值，不重新选择角色默认。 */
    ObjectNode resolveFrozenTextProfilePayload(Long workspaceId, Long profileId, Long version) {
        var row = modelProfileMapper.selectOne(new LambdaQueryWrapper<TbWorkspaceModelProfile>()
                .eq(TbWorkspaceModelProfile::getWorkspaceId, workspaceId)
                .eq(TbWorkspaceModelProfile::getId, profileId)
                .eq(TbWorkspaceModelProfile::getVersion, version)
                .eq(TbWorkspaceModelProfile::getProfileType, PROFILE_TYPE_LLM)
                .eq(TbWorkspaceModelProfile::getStatus, STATUS_ACTIVE));
        if (row == null) throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        return textRowPayload(row);
    }

    /** 精确读取已确认图片配置版本；默认配置切换不改变原图片调用。 */
    ObjectNode resolveFrozenImageProfilePayload(Long workspaceId, Long profileId, Long version) {
        var row = modelProfileMapper.selectOne(new LambdaQueryWrapper<TbWorkspaceModelProfile>()
                .eq(TbWorkspaceModelProfile::getWorkspaceId, workspaceId)
                .eq(TbWorkspaceModelProfile::getId, profileId)
                .eq(TbWorkspaceModelProfile::getVersion, version)
                .eq(TbWorkspaceModelProfile::getProfileType, PROFILE_TYPE_IMAGE)
                .eq(TbWorkspaceModelProfile::getStatus, STATUS_ACTIVE));
        if (row == null) throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        return imageRowPayload(row);
    }

    /**
     * 按 Workspace 解析当前激活图片模型配置。
     *
     * @param workspaceId 工作空间 ID
     * @return 图片模型配置 payload
     */
    ObjectNode resolveImageProfilePayload(Long workspaceId) {
        ObjectNode normalized = profilesPayload(workspaceId);
        ArrayNode profiles = ModelProfilePayloads.arrayValue(normalized.get("image_profiles"));
        String activeId = ModelProfilePayloads.text(normalized.get("active_image_profile_id"));
        ObjectNode found = findProfile(profiles, activeId);
        if (found != null) {
            return normalizeImageProfile(found, 0);
        }
        if (!profiles.isEmpty()) {
            return normalizeImageProfile(ModelProfilePayloads.objectValue(profiles.get(0)), 0);
        }
        return normalizeImageProfile(ModelProfilePayloads.objectNode(), 0);
    }

    /**
     * 解析连接测试使用的文本模型配置。
     *
     * @param workspaceId 工作空间 ID
     * @param payload     测试请求 payload
     * @return 文本模型配置
     */
    ObjectNode resolveTestTextProfilePayload(Long workspaceId, ObjectNode payload) {
        ObjectNode normalized = profilesPayload(workspaceId);
        ArrayNode savedProfiles = ModelProfilePayloads.arrayValue(normalized.get("llm_profiles"));
        ObjectNode rawProfile = ModelProfilePayloads.objectValue(payload == null ? null : payload.get("profile"));
        String profileId = firstText(payload == null ? null : payload.get("profile_id"), rawProfile.get("id"));
        ObjectNode savedProfile = findProfile(savedProfiles, profileId);
        if (!rawProfile.isEmpty()) {
            ObjectNode profile = normalizeTextProfile(rawProfile, 0);
            String key = ModelProfilePayloads.text(profile.get("api_key"));
            if (savedProfile != null && (key.isBlank() || SecretMaskUtils.matchesMaskedSecret(key,
                    ModelProfilePayloads.text(savedProfile.get("api_key"))))) {
                if (!profile.path("base_url").equals(savedProfile.path("base_url"))
                        || !profile.path("provider").equals(savedProfile.path("provider")))
                    throw new BusinessException(Code.PARAM_VERIFY_FAILED, "更换服务地址或协议后请重新填写密钥");
                profile.put("api_key", ModelProfilePayloads.text(savedProfile.get("api_key")));
            }
            return profile;
        }

        String role = ModelProfilePayloads.text(payload == null ? null : payload.get("role")).toLowerCase();
        if (TextModelRuntimeService.ROLE_STRATEGY.equals(role)) {
            return copyTextOrFallback(savedProfiles, ModelProfilePayloads.text(normalized.get("strategy_llm_profile_id")));
        }
        if (TextModelRuntimeService.ROLE_ACTIVE.equals(role)) {
            return copyTextOrFallback(savedProfiles, ModelProfilePayloads.text(normalized.get("active_llm_profile_id")));
        }
        if (TextModelRuntimeService.ROLE_EXECUTOR.equals(role)) {
            return copyTextOrFallback(savedProfiles, ModelProfilePayloads.text(normalized.get("executor_llm_profile_id")));
        }
        if (savedProfile != null) {
            return normalizeTextProfile(savedProfile, 0);
        }
        return copyTextOrFallback(savedProfiles, ModelProfilePayloads.text(normalized.get("executor_llm_profile_id")));
    }

    public WorkspaceRequestContext managementContext(Long workspaceId) {
        WorkspaceRequestContext context = workspaceContextService.resolveCurrent(workspaceId, "ai");
        if (!context.hasPermission(com.pip.studio.common.enums.WorkspacePermissionEnum.WORKSPACE_MANAGE.getValue())) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        return context;
    }

    private ObjectNode formToPayload(ModelProfileSaveForm form) {
        ObjectNode payload = ModelProfilePayloads.objectNode();
        if (form == null) {
            return payload;
        }
        if (form.getLlmProfiles() != null) {
            ArrayNode profiles = ModelProfilePayloads.arrayNode();
            for (TextModelProfileForm item : form.getLlmProfiles()) {
                profiles.add(textProfilePayload(item));
            }
            payload.set("llm_profiles", profiles);
        }
        if (form.getActiveLlmProfileId() != null) {
            payload.put("active_llm_profile_id", ModelProfilePayloads.text(form.getActiveLlmProfileId()));
        }
        if (form.getStrategyLlmProfileId() != null) {
            payload.put("strategy_llm_profile_id", ModelProfilePayloads.text(form.getStrategyLlmProfileId()));
        }
        if (form.getExecutorLlmProfileId() != null) {
            payload.put("executor_llm_profile_id", ModelProfilePayloads.text(form.getExecutorLlmProfileId()));
        }
        if (form.getImageProfiles() != null) {
            ArrayNode profiles = ModelProfilePayloads.arrayNode();
            for (ImageModelProfileForm item : form.getImageProfiles()) {
                profiles.add(imageProfilePayload(item));
            }
            payload.set("image_profiles", profiles);
        }
        if (form.getActiveImageProfileId() != null) {
            payload.put("active_image_profile_id", ModelProfilePayloads.text(form.getActiveImageProfileId()));
        }
        return payload;
    }

    private List<ModelProfileItemVO> toProfileItems(ArrayNode profiles, boolean includeSecret) {
        List<ModelProfileItemVO> result = new ArrayList<>();
        if (profiles == null) {
            return result;
        }
        for (JsonNode profileNode : profiles) {
            ObjectNode profile = ModelProfilePayloads.objectValue(profileNode);
            if (profile.isEmpty()) {
                continue;
            }
            result.add(toProfileItem(profile, includeSecret, true));
        }
        return result;
    }

    private ModelProfileItemVO toProfileItem(ObjectNode profile, boolean includeSecret, boolean maskSecrets) {
        String apiKey = ModelProfilePayloads.text(profile.get("api_key"));
        String apiSecret = includeSecret ? ModelProfilePayloads.text(profile.get("api_secret")) : "";
        return ModelProfileItemVO.builder()
                .id(ModelProfilePayloads.text(profile.get("id")))
                .name(ModelProfilePayloads.text(profile.get("name")))
                .provider(ModelProfilePayloads.text(profile.get("provider")))
                .baseUrl(ModelProfilePayloads.text(profile.get("base_url")))
                .presetKey(ModelProfilePayloads.text(profile.get("preset_key")))
                .websiteUrl(ModelProfilePayloads.text(profile.get("website_url")))
                .apiFormat(ModelProfilePayloads.text(profile.get("api_format")))
                .model(ModelProfilePayloads.text(profile.get("model")))
                .apiKey(maskSecrets ? SecretMaskUtils.mask(apiKey) : apiKey)
                .apiSecret(maskSecrets ? SecretMaskUtils.mask(apiSecret) : apiSecret)
                .active(boolValue(profile.get("active")))
                .strategy(boolValue(profile.get("strategy")))
                .executor(boolValue(profile.get("executor")))
                .build();
    }

    private ObjectNode profilesPayload(Long workspaceId) {
        ObjectNode payload = ModelProfilePayloads.objectNode();
        ArrayNode llmProfiles = ModelProfilePayloads.arrayNode();
        ArrayNode imageProfiles = ModelProfilePayloads.arrayNode();
        if (workspaceId != null) {
            for (TbWorkspaceModelProfile row : listRows(workspaceId)) {
                if (PROFILE_TYPE_IMAGE.equals(row.getProfileType())) {
                    imageProfiles.add(imageRowPayload(row));
                } else if (PROFILE_TYPE_LLM.equals(row.getProfileType())) {
                    llmProfiles.add(textRowPayload(row));
                }
            }
        }
        payload.set("llm_profiles", llmProfiles);
        payload.set("image_profiles", imageProfiles);
        payload.put("active_llm_profile_id", activeProfileId(llmProfiles, "active"));
        payload.put("strategy_llm_profile_id", activeProfileId(llmProfiles, "strategy"));
        payload.put("executor_llm_profile_id", activeProfileId(llmProfiles, "executor"));
        payload.put("active_image_profile_id", activeProfileId(imageProfiles, "active"));
        return normalizePayload(payload, null);
    }

    private List<TbWorkspaceModelProfile> listRows(Long workspaceId) {
        return modelProfileMapper.selectList(new LambdaQueryWrapper<TbWorkspaceModelProfile>()
                .eq(TbWorkspaceModelProfile::getWorkspaceId, workspaceId)
                .eq(TbWorkspaceModelProfile::getStatus, STATUS_ACTIVE)
                .in(TbWorkspaceModelProfile::getProfileType, PROFILE_TYPE_LLM, PROFILE_TYPE_IMAGE)
                .orderByAsc(TbWorkspaceModelProfile::getProfileType)
                .orderByDesc(TbWorkspaceModelProfile::getActive)
                .orderByAsc(TbWorkspaceModelProfile::getCreateTime)
                .orderByAsc(TbWorkspaceModelProfile::getId));
    }

    private ObjectNode textRowPayload(TbWorkspaceModelProfile row) {
        ObjectNode profile = ModelProfilePayloads.objectNode();
        profile.put("id", ModelProfilePayloads.text(row.getProfileId()));
        profile.put("name", ModelProfilePayloads.text(row.getProfileName()));
        profile.put("provider", ModelProfilePayloads.text(row.getProvider()));
        profile.put("base_url", ModelProfilePayloads.text(row.getBaseUrl()));
        applyRowMeta(profile, row);
        profile.put("model", ModelProfilePayloads.text(row.getModel()));
        profile.put("api_key", ModelProfilePayloads.text(row.getApiKey()));
        profile.put("active", Boolean.TRUE.equals(row.getActive()));
        profile.put("strategy", Boolean.TRUE.equals(row.getStrategy()));
        profile.put("executor", Boolean.TRUE.equals(row.getExecutor()));
        return profile;
    }

    private ObjectNode imageRowPayload(TbWorkspaceModelProfile row) {
        ObjectNode profile = ModelProfilePayloads.objectNode();
        profile.put("id", ModelProfilePayloads.text(row.getProfileId()));
        profile.put("name", ModelProfilePayloads.text(row.getProfileName()));
        profile.put("provider", ModelProfilePayloads.text(row.getProvider()));
        profile.put("base_url", ModelProfilePayloads.text(row.getBaseUrl()));
        applyRowMeta(profile, row);
        profile.put("model", ModelProfilePayloads.text(row.getModel()));
        profile.put("api_key", ModelProfilePayloads.text(row.getApiKey()));
        profile.put("api_secret", ModelProfilePayloads.text(row.getApiSecret()));
        profile.put("active", Boolean.TRUE.equals(row.getActive()));
        return profile;
    }

    private String activeProfileId(ArrayNode profiles, String role) {
        if (profiles == null) {
            return "";
        }
        for (JsonNode item : profiles) {
            ObjectNode profile = ModelProfilePayloads.objectValue(item);
            if (profile.path(role).asBoolean(false)) {
                return ModelProfilePayloads.text(profile.get("id"));
            }
        }
        return "";
    }

    private ObjectNode normalizePayload(ObjectNode submitted, ObjectNode fallback) {
        ObjectNode source = submitted == null ? ModelProfilePayloads.objectNode() : submitted.deepCopy();
        ObjectNode current = fallback == null ? ModelProfilePayloads.objectNode() : fallback;
        ArrayNode llmSource = source.has("llm_profiles")
                ? ModelProfilePayloads.arrayValue(source.get("llm_profiles"))
                : ModelProfilePayloads.arrayValue(current.get("llm_profiles"));
        ArrayNode llmProfiles = llmSource.isEmpty() && current.has("llm_profiles") && !source.has("llm_profiles")
                ? ModelProfilePayloads.arrayValue(current.get("llm_profiles"))
                : source.has("llm_profiles")
                ? normalizeTextProfiles(ModelProfilePayloads.arrayValue(source.get("llm_profiles")))
                : normalizeTextProfiles(ModelProfilePayloads.arrayValue(current.get("llm_profiles")));
        String activeLlmId = resolveProfileId(llmProfiles, ModelProfilePayloads.text(source.get("active_llm_profile_id")), ModelProfilePayloads.text(current.get("active_llm_profile_id")));
        String strategyLlmId = resolveProfileId(llmProfiles, ModelProfilePayloads.text(source.get("strategy_llm_profile_id")), ModelProfilePayloads.text(current.get("strategy_llm_profile_id")), activeLlmId);
        String executorLlmId = resolveProfileId(llmProfiles, ModelProfilePayloads.text(source.get("executor_llm_profile_id")), ModelProfilePayloads.text(current.get("executor_llm_profile_id")), activeLlmId);
        markTextProfiles(llmProfiles, activeLlmId, strategyLlmId, executorLlmId);

        ArrayNode imageSource = source.has("image_profiles")
                ? ModelProfilePayloads.arrayValue(source.get("image_profiles"))
                : ModelProfilePayloads.arrayValue(current.get("image_profiles"));
        ArrayNode imageProfiles = imageSource.isEmpty() && current.has("image_profiles") && !source.has("image_profiles")
                ? ModelProfilePayloads.arrayValue(current.get("image_profiles"))
                : source.has("image_profiles")
                ? normalizeImageProfiles(ModelProfilePayloads.arrayValue(source.get("image_profiles")))
                : normalizeImageProfiles(ModelProfilePayloads.arrayValue(current.get("image_profiles")));
        String activeImageId = resolveProfileId(imageProfiles, ModelProfilePayloads.text(source.get("active_image_profile_id")), ModelProfilePayloads.text(current.get("active_image_profile_id")));
        markImageProfiles(imageProfiles, activeImageId);

        ObjectNode result = ModelProfilePayloads.objectNode();
        result.set("llm_profiles", llmProfiles);
        result.set("image_profiles", imageProfiles);
        result.put("active_llm_profile_id", activeLlmId);
        result.put("strategy_llm_profile_id", strategyLlmId);
        result.put("executor_llm_profile_id", executorLlmId);
        result.put("active_image_profile_id", activeImageId);
        return result;
    }

    private ArrayNode normalizeTextProfiles(ArrayNode rawProfiles) {
        ArrayNode result = ModelProfilePayloads.arrayNode();
        ArrayNode source = rawProfiles == null || rawProfiles.isEmpty() ? defaultTextProfiles() : rawProfiles;
        for (int i = 0; i < source.size(); i++) {
            ObjectNode profile = normalizeTextProfile(ModelProfilePayloads.objectValue(source.get(i)), i);
            if (!ModelProfilePayloads.text(profile.get("id")).isBlank()) {
                result.add(profile);
            }
        }
        return result;
    }

    private ArrayNode normalizeImageProfiles(ArrayNode rawProfiles) {
        ArrayNode result = ModelProfilePayloads.arrayNode();
        ArrayNode source = rawProfiles == null || rawProfiles.isEmpty() ? defaultImageProfiles() : rawProfiles;
        for (int i = 0; i < source.size(); i++) {
            ObjectNode profile = normalizeImageProfile(ModelProfilePayloads.objectValue(source.get(i)), i);
            if (!ModelProfilePayloads.text(profile.get("id")).isBlank()) {
                result.add(profile);
            }
        }
        return result;
    }

    private ArrayNode defaultTextProfiles() {
        ArrayNode profiles = ModelProfilePayloads.arrayNode();
        ObjectNode profile = ModelProfilePayloads.objectNode();
        profile.put("id", "default-text");
        profile.put("name", "默认文本模型");
        profile.put("provider", "openai");
        profile.put("base_url", ModelProfilePayloads.DEFAULT_OPENAI_BASE_URL);
        profile.put("website_url", "https://platform.openai.com");
        profile.put("api_format", "openai");
        profile.put("model", ModelProfilePayloads.DEFAULT_TEXT_MODEL);
        profile.put("api_key", "");
        profiles.add(profile);
        return profiles;
    }

    private ArrayNode defaultImageProfiles() {
        ArrayNode profiles = ModelProfilePayloads.arrayNode();
        ObjectNode profile = ModelProfilePayloads.objectNode();
        profile.put("id", "default-image");
        profile.put("name", "默认图片模型");
        profile.put("provider", "openai");
        profile.put("base_url", ModelProfilePayloads.DEFAULT_OPENAI_BASE_URL);
        profile.put("website_url", "https://platform.openai.com");
        profile.put("api_format", "openai");
        profile.put("model", ModelProfilePayloads.DEFAULT_IMAGE_MODEL);
        profile.put("api_key", "");
        profile.put("api_secret", "");
        profiles.add(profile);
        return profiles;
    }

    private ObjectNode normalizeTextProfile(ObjectNode source, int index) {
        ObjectNode profile = source == null ? ModelProfilePayloads.objectNode() : source;
        String provider = ModelProfilePayloads.normalizeProtocol(firstText(profile.get("provider"), profile.get("llm_provider")), "openai");
        String model = ModelProfilePayloads.blankDefault(
                ModelProfilePayloads.normalizeTextModelName(firstText(profile.get("model"), profile.get("llm_model"))),
                ModelProfilePayloads.DEFAULT_TEXT_MODEL
        );
        ObjectNode result = ModelProfilePayloads.objectNode();
        result.put("id", ModelProfilePayloads.blankDefault(profile.get("id"), "text-profile-" + (index + 1)));
        result.put("name", ModelProfilePayloads.blankDefault(profile.get("name"), "文本模型 " + (index + 1)));
        result.put("provider", provider);
        result.put("base_url", ModelProfilePayloads.blankDefault(
                firstText(profile.get("base_url"), profile.get("llm_base_url")),
                ModelProfilePayloads.defaultBaseUrlForProtocol(provider)
        ));
        result.put("preset_key", firstText(profile.get("preset_key"), profile.get("presetKey")));
        result.put("website_url", firstText(profile.get("website_url"), profile.get("websiteUrl")));
        result.put("api_format", normalizeApiFormat(firstText(profile.get("api_format"), profile.get("apiFormat"), provider)));
        result.put("model", model);
        result.put("api_key", firstText(profile.get("api_key"), profile.get("llm_api_key")));
        return result;
    }

    private ObjectNode normalizeImageProfile(ObjectNode source, int index) {
        ObjectNode profile = source == null ? ModelProfilePayloads.objectNode() : source;
        String baseUrl = firstText(profile.get("base_url"), profile.get("image_base_url"));
        String model = firstText(profile.get("model"), profile.get("image_model"));
        String provider = ModelProfilePayloads.resolveImageProvider(firstText(profile.get("provider"), profile.get("image_provider")), baseUrl, model, "openai");
        ObjectNode result = ModelProfilePayloads.objectNode();
        result.put("id", ModelProfilePayloads.blankDefault(profile.get("id"), "image-profile-" + (index + 1)));
        result.put("name", ModelProfilePayloads.blankDefault(profile.get("name"), "图片模型 " + (index + 1)));
        result.put("provider", provider);
        result.put("base_url", ModelProfilePayloads.blankDefault(baseUrl, ModelProfilePayloads.defaultImageBaseUrlForProvider(provider)));
        result.put("preset_key", firstText(profile.get("preset_key"), profile.get("presetKey")));
        result.put("website_url", firstText(profile.get("website_url"), profile.get("websiteUrl")));
        result.put("api_format", normalizeApiFormat(firstText(profile.get("api_format"), profile.get("apiFormat"), provider)));
        result.put("model", ModelProfilePayloads.blankDefault(model, ModelProfilePayloads.defaultImageModelForProvider(provider)));
        result.put("api_key", firstText(profile.get("api_key"), profile.get("image_api_key")));
        result.put("api_secret", firstText(profile.get("api_secret"), profile.get("image_api_secret")));
        return result;
    }

    private ObjectNode copyTextOrFallback(ArrayNode profiles, String profileId) {
        ObjectNode found = findProfile(profiles, profileId);
        if (found != null) {
            return normalizeTextProfile(found, 0);
        }
        if (profiles != null && !profiles.isEmpty()) {
            return normalizeTextProfile(ModelProfilePayloads.objectValue(profiles.get(0)), 0);
        }
        return normalizeTextProfile(ModelProfilePayloads.objectNode(), 0);
    }

    private void markTextProfiles(ArrayNode profiles, String activeId, String strategyId, String executorId) {
        for (JsonNode profileNode : profiles) {
            ObjectNode profile = ModelProfilePayloads.objectValue(profileNode);
            profile.put("active", ModelProfilePayloads.text(profile.get("id")).equals(ModelProfilePayloads.text(activeId)));
            profile.put("strategy", ModelProfilePayloads.text(profile.get("id")).equals(ModelProfilePayloads.text(strategyId)));
            profile.put("executor", ModelProfilePayloads.text(profile.get("id")).equals(ModelProfilePayloads.text(executorId)));
        }
    }

    private void markImageProfiles(ArrayNode profiles, String activeId) {
        for (JsonNode profileNode : profiles) {
            ObjectNode profile = ModelProfilePayloads.objectValue(profileNode);
            profile.put("active", ModelProfilePayloads.text(profile.get("id")).equals(ModelProfilePayloads.text(activeId)));
        }
    }

    private String resolveProfileId(ArrayNode profiles, String... preferredIds) {
        for (String preferredId : preferredIds) {
            String preferred = ModelProfilePayloads.text(preferredId);
            if (!preferred.isBlank() && findProfile(profiles, preferred) != null) {
                return preferred;
            }
        }
        return profiles == null || profiles.isEmpty() ? "" : ModelProfilePayloads.text(profiles.get(0).get("id"));
    }

    private void replaceWorkspaceProfiles(WorkspaceRequestContext context, ObjectNode normalized, Long userId) {
        Long workspaceId = context.getWorkspaceId();
        modelProfileMapper.update(null, new LambdaUpdateWrapper<TbWorkspaceModelProfile>()
                .eq(TbWorkspaceModelProfile::getWorkspaceId, workspaceId)
                .in(TbWorkspaceModelProfile::getProfileType, PROFILE_TYPE_LLM, PROFILE_TYPE_IMAGE)
                .eq(TbWorkspaceModelProfile::getStatus, STATUS_ACTIVE)
                .set(TbWorkspaceModelProfile::getStatus, "replaced")
                .set(TbWorkspaceModelProfile::getUpdateUserId, userId == null ? 0L : userId));
        ArrayNode llmProfiles = ModelProfilePayloads.arrayValue(normalized.get("llm_profiles"));
        for (JsonNode profileNode : llmProfiles) {
            modelProfileMapper.insert(rowFromProfile(context, PROFILE_TYPE_LLM, ModelProfilePayloads.objectValue(profileNode), userId));
        }
        ArrayNode imageProfiles = ModelProfilePayloads.arrayValue(normalized.get("image_profiles"));
        for (JsonNode profileNode : imageProfiles) {
            modelProfileMapper.insert(rowFromProfile(context, PROFILE_TYPE_IMAGE, ModelProfilePayloads.objectValue(profileNode), userId));
        }
    }

    private TbWorkspaceModelProfile rowFromProfile(WorkspaceRequestContext context, String type, ObjectNode profile, Long userId) {
        TbWorkspaceModelProfile row = new TbWorkspaceModelProfile();
        row.setWorkspaceId(context.getWorkspaceId());
        row.setProfileId(ModelProfilePayloads.text(profile.get("id")));
        row.setProfileType(type);
        row.setProfileName(ModelProfilePayloads.text(profile.get("name")));
        row.setProvider(ModelProfilePayloads.text(profile.get("provider")));
        row.setBaseUrl(ModelProfilePayloads.text(profile.get("base_url")));
        row.setModel(ModelProfilePayloads.text(profile.get("model")));
        row.setApiKey(ModelProfilePayloads.text(profile.get("api_key")));
        row.setApiSecret(PROFILE_TYPE_IMAGE.equals(type) ? ModelProfilePayloads.text(profile.get("api_secret")) : "");
        row.setActive(profile.path("active").asBoolean(false));
        row.setStrategy(PROFILE_TYPE_LLM.equals(type) && profile.path("strategy").asBoolean(false));
        row.setExecutor(PROFILE_TYPE_LLM.equals(type) && profile.path("executor").asBoolean(false));
        row.setStatus(STATUS_ACTIVE);
        row.setMetaJson(profileMetaJson(profile));
        row.setCreateUserId(userId == null ? 0L : userId);
        row.setUpdateUserId(userId == null ? 0L : userId);
        return row;
    }

    private void applyRowMeta(ObjectNode profile, TbWorkspaceModelProfile row) {
        ObjectNode meta = ModelProfilePayloads.objectValue(row == null ? "" : row.getMetaJson());
        profile.put("preset_key", ModelProfilePayloads.text(meta.get("preset_key")));
        profile.put("website_url", ModelProfilePayloads.text(meta.get(META_WEBSITE_URL)));
        profile.put("api_format", normalizeApiFormat(ModelProfilePayloads.text(meta.get(META_API_FORMAT))));
    }

    private String profileMetaJson(ObjectNode profile) {
        ObjectNode meta = ModelProfilePayloads.objectNode();
        meta.put("preset_key", ModelProfilePayloads.text(profile == null ? null : profile.get("preset_key")));
        meta.put(META_WEBSITE_URL, ModelProfilePayloads.text(profile == null ? null : profile.get("website_url")));
        meta.put(META_API_FORMAT, normalizeApiFormat(ModelProfilePayloads.text(profile == null ? null : profile.get("api_format"))));
        return ModelProfilePayloads.toJsonString(meta);
    }

    private String normalizeApiFormat(String value) {
        String text = ModelProfilePayloads.text(value).toLowerCase();
        return "anthropic".equals(text) ? "anthropic" : "openai";
    }

    private Boolean boolValue(JsonNode value) {
        if (value == null || value.isNull()) {
            return false;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        return "true".equalsIgnoreCase(ModelProfilePayloads.text(value));
    }

    private ObjectNode textProfilePayload(TextModelProfileForm form) {
        ObjectNode profile = ModelProfilePayloads.objectNode();
        if (form == null) {
            return profile;
        }
        profile.put("id", ModelProfilePayloads.text(form.getId()));
        profile.put("name", ModelProfilePayloads.text(form.getName()));
        profile.put("provider", ModelProfilePayloads.text(form.getProvider()));
        profile.put("base_url", ModelProfilePayloads.text(form.getBaseUrl()));
        profile.put("preset_key", ModelProfilePayloads.text(form.getPresetKey()));
        profile.put("website_url", ModelProfilePayloads.text(form.getWebsiteUrl()));
        profile.put("api_format", ModelProfilePayloads.text(form.getApiFormat()));
        profile.put("model", ModelProfilePayloads.text(form.getModel()));
        profile.put("api_key", ModelProfilePayloads.text(form.getApiKey()));
        return profile;
    }

    private ObjectNode imageProfilePayload(ImageModelProfileForm form) {
        ObjectNode profile = ModelProfilePayloads.objectNode();
        if (form == null) {
            return profile;
        }
        profile.put("id", ModelProfilePayloads.text(form.getId()));
        profile.put("name", ModelProfilePayloads.text(form.getName()));
        profile.put("provider", ModelProfilePayloads.text(form.getProvider()));
        profile.put("base_url", ModelProfilePayloads.text(form.getBaseUrl()));
        profile.put("preset_key", ModelProfilePayloads.text(form.getPresetKey()));
        profile.put("website_url", ModelProfilePayloads.text(form.getWebsiteUrl()));
        profile.put("api_format", ModelProfilePayloads.text(form.getApiFormat()));
        profile.put("model", ModelProfilePayloads.text(form.getModel()));
        profile.put("api_key", ModelProfilePayloads.text(form.getApiKey()));
        profile.put("api_secret", ModelProfilePayloads.text(form.getApiSecret()));
        return profile;
    }

    private void preserveSubmittedMaskedSecrets(ObjectNode payload, ObjectNode current) {
        if (payload.has("llm_profiles")) {
            preserveProfileListMaskedSecrets(
                    ModelProfilePayloads.arrayValue(payload.get("llm_profiles")),
                    ModelProfilePayloads.arrayValue(current.get("llm_profiles")),
                    false
            );
        }
        if (payload.has("image_profiles")) {
            preserveProfileListMaskedSecrets(
                    ModelProfilePayloads.arrayValue(payload.get("image_profiles")),
                    ModelProfilePayloads.arrayValue(current.get("image_profiles")),
                    true
            );
        }
    }

    private void preserveProfileListMaskedSecrets(ArrayNode submittedProfiles, ArrayNode currentProfiles, boolean includeSecret) {
        if (submittedProfiles == null || currentProfiles == null) {
            return;
        }
        for (int i = 0; i < submittedProfiles.size(); i++) {
            ObjectNode submitted = ModelProfilePayloads.objectValue(submittedProfiles.get(i));
            if (submitted.isEmpty()) {
                continue;
            }
            ObjectNode current = findProfile(currentProfiles, ModelProfilePayloads.text(submitted.get("id")));
            if (current == null) {
                continue;
            }
            boolean keepKey = SecretMaskUtils.matchesMaskedSecret(ModelProfilePayloads.text(submitted.get("api_key")),
                    ModelProfilePayloads.text(current.get("api_key")));
            boolean keepSecret = includeSecret && SecretMaskUtils.matchesMaskedSecret(ModelProfilePayloads.text(submitted.get("api_secret")),
                    ModelProfilePayloads.text(current.get("api_secret")));
            if ((keepKey || keepSecret) && (!submitted.path("base_url").equals(current.path("base_url"))
                    || !submitted.path("provider").equals(current.path("provider")))) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED, "更换服务地址或协议后请重新填写密钥");
            }
            if (keepKey) {
                submitted.put("api_key", ModelProfilePayloads.text(current.get("api_key")));
            }
            if (keepSecret) {
                submitted.put("api_secret", ModelProfilePayloads.text(current.get("api_secret")));
            }
        }
    }

    private ObjectNode findProfile(ArrayNode profiles, String profileId) {
        String target = ModelProfilePayloads.text(profileId);
        if (target.isBlank()) {
            return null;
        }
        for (JsonNode profileNode : profiles) {
            ObjectNode profile = ModelProfilePayloads.objectValue(profileNode);
            if (target.equals(ModelProfilePayloads.text(profile.get("id")))) {
                return profile;
            }
        }
        return null;
    }

    private String firstText(Object... values) {
        for (Object value : values) {
            String text = ModelProfilePayloads.text(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }
}
