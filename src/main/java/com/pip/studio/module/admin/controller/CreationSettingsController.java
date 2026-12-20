package com.pip.studio.module.admin.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.result.*;
import com.pip.studio.module.admin.service.AdminAccessService;
import com.pip.studio.module.ai.service.CreationSystemSettings;
import com.pip.studio.module.ai.service.ModelProbeService;
import com.pip.studio.module.ai.service.SystemDefaultModelService;
import com.pip.studio.module.content.service.CreationPromptLibrary;
import com.pip.studio.module.content.service.CreationPromptLibrary.Template;
import com.pip.studio.module.user.service.UserService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.*;

/** 管理端创作配置；厂商公开元数据与检测密钥不共用读接口。 */
@RestController @RequestMapping("/ai") @RequiredArgsConstructor
public class CreationSettingsController {
    private final CreationSystemSettings config;
    private final ModelProbeService probes;

    @PostMapping("/admin/modelDefault/{type}/test")
    public BaseResult<?> test(@PathVariable String type, @RequestBody @Valid SystemDefaultModelService.Form form, HttpSession session) {
        admin(session);
        return BaseResultFactory.creatSuccessResult(probes.platform(type,form));
    }
    private final SystemDefaultModelService defaults;
    private final CreationPromptLibrary prompts;
    private final UserService users;
    private final AdminAccessService access;
    private void admin(HttpSession session) { access.requireAdmin(users.currentUserIdentity(session)); }
    public record PromptForm(@NotNull Template key, @NotNull @Size(max=64000) String text) {}
    public record SecretForm(@NotBlank @Size(max=4096) String apiKey) { @Override public String toString(){return "SecretForm[redacted]";} }
    @GetMapping("/providers") public BaseResult<JsonNode> providers(HttpSession session) {
        users.currentUserIdentity(session); return BaseResultFactory.creatSuccessResult(config.providers());
    }
    @PostMapping("/admin/providers") public BaseResult<?> providers(@RequestBody JsonNode rows,HttpSession session) {
        admin(session); config.saveProviders(rows); return BaseResultFactory.creatEmptySuccessResult();
    }
    @GetMapping("/admin/detector") public BaseResult<?> detector(HttpSession session) {
        admin(session); return BaseResultFactory.creatSuccessResult(Map.of("configured",config.detectorConfigured()));
    }
    @GetMapping("/admin/modelDefault/{type}") public BaseResult<?> defaultModel(@PathVariable String type,HttpSession session) {
        admin(session); return BaseResultFactory.creatSuccessResult(defaults.get(type));
    }
    @PostMapping("/admin/modelDefault/{type}") public BaseResult<?> defaultModel(@PathVariable String type,@RequestBody @Valid SystemDefaultModelService.Form form,HttpSession session) {
        var actor=users.currentUserIdentity(session); access.requireAdmin(actor);
        return BaseResultFactory.creatSuccessResult(defaults.save(actor,type,form));
    }
    @GetMapping("/admin/mediaDefault/{type}") public BaseResult<?> mediaDefault(@PathVariable String type, HttpSession session) {
        admin(session); return BaseResultFactory.creatSuccessResult(config.mediaDefault(type));
    }
    @PostMapping("/admin/mediaDefault/{type}") public BaseResult<?> mediaDefault(@PathVariable String type, @RequestBody CreationSystemSettings.MediaDefault form, HttpSession session) {
        admin(session); config.saveMediaDefault(type, form); return BaseResultFactory.creatEmptySuccessResult();
    }
    @PostMapping("/admin/detector") public BaseResult<?> detector(@RequestBody @Valid SecretForm form,HttpSession session) {
        admin(session); config.setDetectorKey(form.apiKey()); return BaseResultFactory.creatEmptySuccessResult();
    }
    @GetMapping("/admin/prompts") public BaseResult<?> prompts(HttpSession session) {
        admin(session); return BaseResultFactory.creatSuccessResult(Arrays.stream(Template.values()).map(t -> Map.of("key",t.name(),"label",t.label,"text",prompts.resolve(t),"original",t.original())).toList());
    }
    @PostMapping("/admin/prompts") public BaseResult<?> prompts(@RequestBody @Valid PromptForm form,HttpSession session) {
        admin(session); prompts.save(form.key(), form.text()); return BaseResultFactory.creatEmptySuccessResult();
    }
}
