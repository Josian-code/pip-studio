package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.service.SystemSettingService;
import com.pip.studio.module.ai.mapper.TbManagedModelPolicyMapper;
import com.pip.studio.module.ai.model.dto.*;
import com.pip.studio.module.ai.model.form.*;
import com.pip.studio.module.external.ai.config.SystemModelBindings;
import com.pip.studio.module.external.ai.config.SystemModelBindings.Binding;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.net.URI;
import java.util.*;

/** 系统模型表单按厂商目录解析，只有已登记额度、执行器支持的配置才成为托管调用策略。 */
@Service @RequiredArgsConstructor
public class SystemDefaultModelService {
    private final CreationSystemSettings catalog;
    private final SystemSettingService store;
    private final ManagedModelPolicyService policies;
    private final TbManagedModelPolicyMapper locks;
    private final SystemModelBindings bindings;
    private final ObjectMapper json;

    public record Form(@NotNull String revision, boolean clear, String providerKey, String name, String websiteUrl,
                       String apiFormat, String baseUrl, String model, @Size(max=4096) String apiKey,
                       @Size(max=4096) String apiSecret, @Valid TextModelPriceSpecDTO textPrice, @Valid ImageModelPriceSpecDTO imagePrice) {
        @Override public String toString() { return "SystemModelForm[redacted]"; }
    }
    public record View(String revision, String providerKey, String name, String websiteUrl, String apiFormat, String baseUrl,
                       String model, String status, TextModelPriceSpecDTO textPrice, ImageModelPriceSpecDTO imagePrice) {}

    private String slot(String type) {
        if (!Set.of("llm","image","video","audio").contains(type)) throw invalid("未知模型类型");
        return "ai.system.profile." + type;
    }
    private CreationModelRoleEnum role(String type) {
        return switch(type) { case "llm" -> CreationModelRoleEnum.EXECUTOR; case "image" -> CreationModelRoleEnum.IMAGE; default -> null; };
    }
    public View get(String type) {
        String raw = store.getValueJson(slot(type));
        if (!raw.isBlank()) {
            try {return json.readValue(raw, View.class);} catch (java.io.IOException ex) {throw invalid("默认模型配置无法读取");}
        }
        var role = role(type);
        var old = role == null ? null : policies.selectedDefault(role);
        String model = old != null ? old.spec().model() : role == null ? catalog.mediaDefault(type).model() : "";
        return new View(old != null ? old.id()+":"+old.version() : model, "",old == null ? "" : old.name(),"","","",model,
                model.isBlank()?"empty":"legacy",old == null ? null : old.spec().textPrice(),old == null ? null : old.spec().imagePrice());
    }
    @Transactional(rollbackFor=Exception.class)
    public View save(CurrentUserIdentity actor, String type, Form form) {
        String slot = slot(type);
        locks.lockControl(slot);
        View old = get(type);
        if (!Objects.equals(old.revision(), form.revision())) throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
        View next;
        if (form.clear()) {
            select(actor, type, null);
            next = new View(UUID.randomUUID().toString(),"","","","","","","empty",null,null);
        } else {
            var previous = SystemModelBindings.owns(old.revision()) ? bindings.read(old.revision()) : null;
            var resolved = resolve(type, form, previous);
            String name = resolved.name(), format = resolved.format(), site = resolved.site(), model = resolved.model();
            String base = resolved.binding().baseUrl(), protocol = resolved.binding().protocol();
            String ref = bindings.save(resolved.binding());
            boolean supported = protocol.equals("text.openai") || (protocol.equals("image.openai") && model.equals("gpt-image-1"));
            boolean priced = supported && (type.equals("llm") ? form.textPrice()!=null : form.imagePrice()!=null);
            ManagedModelPolicySnapshotDTO target = null;
            if (priced) {
                var role = role(type);
                var spec = new ManagedModelSpecDTO(1,ref,model,32000,role.isImage()?null:4096,120,
                        role.isImage()?List.of("1024x1024","1536x1024","1024x1536"):List.of(),"供应商的数据保留和处理规则尚未核实。",
                        role.isImage()?null:form.textPrice(), role.isImage()?form.imagePrice():null);
                target=policies.create(actor,new ManagedModelPolicyCreateForm(ref,name,role,spec));
                target=policies.setEnabled(actor,new ManagedModelPolicyStateForm(target.id(),target.version(),true));
            }
            select(actor,type,target);
            next=new View(ref,form.providerKey(),name,site,format,base,model,priced?"ready":supported?"needs_price":"stored",priced?form.textPrice():null,priced?form.imagePrice():null);
        }
        store.saveValueJson(slot,json.valueToTree(next).toString());
        return next;
    }
    /** 管理台与个人音视频共用厂商字段和凭据目标校验。 */
    record Resolved(String name, String format, String site, String model, Binding binding) {}

    Resolved resolve(String type, Form form, Binding previous) {
        JsonNode provider = null;
        for (var row : catalog.providers()) if (row.path("type").asText().equals(type) && row.path("bindingKey").asText(row.path("key").asText()).equals(form.providerKey())) {provider=row; break;}
        if (provider == null) throw invalid("请选择对应类型的模型厂商");
        var fields = new HashSet<String>(); provider.path("fields").forEach(f -> fields.add(f.asText()));
        String base = field(provider,fields,"baseUrl",form.baseUrl());
        String model = field(provider,fields,"model",form.model());
        String name = fields.contains("name") ? clean(form.name()) : "";
        if (name.isEmpty()) name=provider.path("label").asText();
        String format = field(provider,fields,"apiFormat",form.apiFormat());
        String site = field(provider,fields,"websiteUrl",form.websiteUrl());
        if (!Set.of("openai","anthropic").contains(format) || !model.matches("[A-Za-z0-9][A-Za-z0-9._:/-]{0,254}") || name.length()>128 || site.length()>2048) throw invalid("请检查模型名称、配置名称和 API 格式");
        validateUrl(base);
        String protocol = switch(type) {case "llm" -> "text."+format; case "image" -> "image."+provider.path("protocol").asText(); default -> type+"."+provider.path("protocol").asText();};
        boolean sameTarget = previous!=null && previous.type().equals(type) && previous.providerKey().equals(form.providerKey()) && previous.baseUrl().equals(base) && previous.protocol().equals(protocol);
        String key = secret(form.apiKey(),sameTarget?previous.apiKey():null);
        String secret = fields.contains("apiSecret") ? secret(form.apiSecret(),sameTarget?previous.apiSecret():null) : "";
        return new Resolved(name, format, site, model, new Binding(type, form.providerKey(), protocol, base, key, secret));
    }

    Resolved forTest(String type, Form form) {
        var current = get(type);
        if (!Objects.equals(form.revision(), current.revision())) throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
        return resolve(type, form, SystemModelBindings.owns(current.revision()) ? bindings.read(current.revision()) : null);
    }

    private void select(CurrentUserIdentity actor, String type, ManagedModelPolicySnapshotDTO next) {
        var role = role(type); if(role==null) return;
        var old=policies.selectedDefault(role);
        var change=new ManagedModelDefaultForm(role,old==null?null:old.id(),old==null?null:old.version(),next==null?null:next.id(),next==null?null:next.version());
        if (role.isImage()) policies.selectDefault(actor,change);
        else {var planning=policies.selectedDefault(CreationModelRoleEnum.STRATEGY); policies.selectTextDefault(actor,change,planning==null?null:planning.id(),planning==null?null:planning.version());}
    }
    private static String field(JsonNode row, Set<String> fields, String key, String supplied) {
        return fields.contains(key) && supplied!=null ? clean(supplied) : row.path(key).asText();
    }
    private static String clean(String value) {return value==null?"":value.strip();}
    private static String secret(String supplied,String previous) {
        String result=clean(supplied); if(result.isEmpty()) result=clean(previous);
        if(!result.matches("[!-~]{1,4096}")) throw invalid("首次配置或更换厂商、协议、请求地址时，请重新填写密钥");
        return result;
    }
    private static void validateUrl(String url) {
        try {var u=URI.create(url); if(url.length()>2048 || !"https".equals(u.getScheme()) || u.getHost()==null || u.getRawUserInfo()!=null || u.getRawQuery()!=null || u.getRawFragment()!=null || u.getPort()==0 || u.getPort()>65535) throw invalid("请填写有效的 HTTPS 请求地址");}
        catch(IllegalArgumentException ex) {throw invalid("请填写有效的 HTTPS 请求地址");}
    }
    private static BusinessException invalid(String message){return new BusinessException(Code.SYSTEM_CONFIG_INVALID,message);}
}
