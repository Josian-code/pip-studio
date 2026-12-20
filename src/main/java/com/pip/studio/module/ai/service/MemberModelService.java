package com.pip.studio.module.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.security.CredentialCipher;
import com.pip.studio.module.ai.entity.TbWorkspaceModelProfile;
import com.pip.studio.module.ai.mapper.TbManagedModelPolicyMapper;
import com.pip.studio.module.ai.mapper.TbWorkspaceModelProfileMapper;
import com.pip.studio.module.external.ai.config.SystemModelBindings.Binding;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** 每个空间的成员独立选源。只把非秘密字段交给设置页，密钥与成员、空间、类型绑定。 */
@Service
@RequiredArgsConstructor
public class MemberModelService {
    private static final List<String> TYPES = List.of("llm", "image", "video", "audio", "zhuque");
    private final TbWorkspaceModelProfileMapper profiles;
    private final TbManagedModelPolicyMapper locks;
    private final SystemDefaultModelService defaults;
    private final CreationSystemSettings system;
    private final CredentialCipher cipher;
    private final ObjectMapper json;

    public record Change(@NotNull @Positive Long workspaceId, @NotBlank String type, @NotNull String revision,
                         @NotNull Boolean personal, boolean clear, @Valid SystemDefaultModelService.Form profile,
                         @Size(max=4096) String apiKey) {
        @Override public String toString() { return "MemberModelChange[redacted]"; }
    }
    public record View(String type, String revision, boolean personal, boolean configured,
                       String platformModel, String platformStatus, Media media, boolean canManage) {}
    public record Media(String providerKey, String name, String websiteUrl, String apiFormat, String baseUrl, String model) {}
    public record DetectorRef(boolean personal, String revision) {}
    private record State(String revision, boolean personal, Media media, String keyId, String encrypted) {
        @Override public String toString() {return "State[redacted]";}
    }

    private String memberKey(WorkspaceRequestContext ctx, String type) {
        if (!TYPES.contains(type) || ctx.getWorkspaceId()==null || ctx.getOperatorUserId()==null)
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return ctx.getOperatorUserId()+"."+type;
    }
    private byte[] aad(WorkspaceRequestContext ctx, String type) {
        return ("member.model."+ctx.getWorkspaceId()+"."+memberKey(ctx,type)).getBytes(StandardCharsets.UTF_8);
    }
    private TbWorkspaceModelProfile row(WorkspaceRequestContext ctx, String type) {
        return profiles.selectOne(new LambdaQueryWrapper<TbWorkspaceModelProfile>()
                .eq(TbWorkspaceModelProfile::getWorkspaceId,ctx.getWorkspaceId())
                .eq(TbWorkspaceModelProfile::getProfileType,"preference")
                .eq(TbWorkspaceModelProfile::getProfileId,memberKey(ctx,type))
                .eq(TbWorkspaceModelProfile::getCreateUserId,ctx.getOperatorUserId())
                .eq(TbWorkspaceModelProfile::getStatus,"active"));
    }
    private State read(TbWorkspaceModelProfile row) {
        if (row == null) return new State("",false,null,"","");
        try { return json.readValue(row.getMetaJson(),State.class); }
        catch(java.io.IOException e) { throw new BusinessException(Code.SYSTEM_CONFIG_INVALID); }
    }
    private boolean hasModel(WorkspaceRequestContext ctx, String type) {
        var ready = profiles.selectConfigurationReadiness(ctx.getWorkspaceId(),type,
                "image".equals(type) ? "image" : "executor", "active");
        return ready != null && ready.credentialConfigured();
    }
    /** 第一次切换前保留老用户有效的空间模型，新用户直接采用系统默认。 */
    public boolean personal(WorkspaceRequestContext ctx, CreationModelRoleEnum role) {
        String type = role.isImage() ? "image" : "llm";
        var pref = read(row(ctx,type));
        return pref.revision().isEmpty() ? hasModel(ctx,type) : pref.personal();
    }
    public List<View> list(WorkspaceRequestContext ctx) {
        return TYPES.stream().map(type -> view(ctx,type,read(row(ctx,type)))).toList();
    }
    private View view(WorkspaceRequestContext ctx,String type,State state) {
        boolean detector = type.equals("zhuque");
        var platform = detector ? null : defaults.get(type);
        boolean model = type.equals("llm") || type.equals("image");
        boolean configured = model ? hasModel(ctx,type) : !state.encrypted().isBlank();
        return new View(type,state.revision(),state.revision().isEmpty() ? model && configured : state.personal(),
                configured,detector ? "腾讯朱雀" : platform.model(),
                detector ? (system.detectorConfigured() ? "ready":"empty") : platform.status(),state.media(),
                !model || ctx.hasPermission(WorkspacePermissionEnum.WORKSPACE_MANAGE.getValue()));
    }
    @Transactional(rollbackFor=Exception.class)
    public View save(WorkspaceRequestContext ctx, Change change) {
        String type=change.type();
        String key=memberKey(ctx,type);
        if (!Objects.equals(ctx.getWorkspaceId(),change.workspaceId()) || change.clear() && change.personal())
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        locks.lockControl("member.model."+ctx.getWorkspaceId()+"."+key);
        var existing=row(ctx,type);
        State old=read(existing);
        if(!old.revision().equals(change.revision())) throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
        State next=update(ctx,change,old);
        var entity=existing==null ? new TbWorkspaceModelProfile() : existing;
        entity.setWorkspaceId(ctx.getWorkspaceId());
        entity.setProfileId(key);
        entity.setProfileType("preference");
        entity.setStatus("active");
        entity.setCreateUserId(ctx.getOperatorUserId());
        entity.setUpdateUserId(ctx.getOperatorUserId());
        entity.setMetaJson(json.valueToTree(next).toString());
        if ((existing==null ? profiles.insert(entity) : profiles.updateById(entity))!=1)
            throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
        return view(ctx,type,next);
    }
    private State update(WorkspaceRequestContext ctx,Change change,State old) {
        String type=change.type(), revision=UUID.randomUUID().toString();
        if(change.clear()) return new State(revision,false,null,"","");
        Media media=old.media();
        String value=null;
        if(type.equals("llm") || type.equals("image")) {
            if(change.profile()!=null || change.apiKey()!=null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        } else if(type.equals("zhuque")) {
            if(change.apiKey()!=null && !change.apiKey().isBlank()) {
                value=change.apiKey().strip();
                if(!value.matches("[!-~]{1,4096}")) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
        } else if(change.profile()!=null) {
            var resolved=resolveMedia(ctx,change,old);
            var binding=resolved.binding();
            value=json.valueToTree(binding).toString();
            media=new Media(binding.providerKey(),resolved.name(),resolved.site(),resolved.format(),binding.baseUrl(),resolved.model());
        }
        String id=value==null ? old.keyId() : cipher.activeKeyId();
        String encrypted=value==null ? old.encrypted() : cipher.encrypt(value,id,aad(ctx,type));
        if (change.personal() && !type.equals("llm") && !type.equals("image") && encrypted.isEmpty())
            throw new BusinessException(Code.PARAM_VERIFY_FAILED,"请先填写个人配置");
        return new State(revision,change.personal(),media,id,encrypted);
    }
    private SystemDefaultModelService.Resolved resolveMedia(WorkspaceRequestContext ctx,Change change,State old) {
        try {
            var saved=old.encrypted().isBlank()?null:json.readValue(cipher.decrypt(old.encrypted(),old.keyId(),
                    aad(ctx,change.type())),Binding.class);
            return defaults.resolve(change.type(),change.profile(),saved);
        } catch(java.io.IOException ex) {throw new BusinessException(Code.SYSTEM_CONFIG_INVALID);}
    }
    SystemDefaultModelService.Resolved mediaForTest(WorkspaceRequestContext ctx,Change change) {
        if(!Set.of("video","audio").contains(change.type()) || change.profile()==null)
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        State old=read(row(ctx,change.type()));
        if(!old.revision().equals(change.revision())) throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
        return resolveMedia(ctx,change,old);
    }
    public DetectorRef detector(WorkspaceRequestContext ctx) {
        State state=read(row(ctx,"zhuque"));
        if(state.personal() ? state.encrypted().isEmpty() : !system.detectorConfigured())
            throw new BusinessException(Code.AIGC_DETECTION_FAILED,"请在模型配置中选择已配置的朱雀检测服务");
        return new DetectorRef(state.personal(),state.personal()?state.revision():"");
    }
    public String detectorKey(WorkspaceRequestContext ctx,DetectorRef ref) {
        if(ref==null || !ref.personal()) return system.detectorCredential();
        var state=read(row(ctx,"zhuque"));
        if(!state.personal() || !state.revision().equals(ref.revision()))
            throw new BusinessException(Code.AIGC_DETECTION_FAILED,"个人检测配置已变更，请重新发起检测");
        return cipher.decrypt(state.encrypted(),state.keyId(),aad(ctx,"zhuque"));
    }
}
