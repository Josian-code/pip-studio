package com.pip.studio.module.content.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.form.LegacyGalleryHandoffForm;
import com.pip.studio.module.content.model.vo.LegacyGalleryHandoffVO;
import com.pip.studio.module.content.service.LegacyGalleryHandoffService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 旧贴图完成稿短期交接 HTTP 入口；不调用模型、素材归档或平台投递。 */
@RestController
@RequestMapping("/content/legacy/gallery-handoff")
@RequiredArgsConstructor
public class LegacyGalleryHandoffController {
    private final WorkspaceContextService contexts;
    private final LegacyGalleryHandoffService handoffs;

    /** 将当前编辑器完成稿提交给共享短会话；URL 只携带返回的随机 ID。 */
    @PostMapping("/stage")
    public ResponseEntity<BaseResult<LegacyGalleryHandoffVO>> stage(@Valid @RequestBody LegacyGalleryHandoffForm form) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(BaseResultFactory.creatSuccessResult(
                LegacyGalleryHandoffVO.from(handoffs.stage(contexts.resolveCurrent(form.workspaceId(), "web"), form))));
    }

    /** 刷新后按原空间和操作者只读恢复；未命中不能创建替代完成稿。 */
    @GetMapping("/detail")
    public ResponseEntity<BaseResult<LegacyGalleryHandoffVO>> detail(@RequestParam Long workspaceId, @RequestParam String id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(BaseResultFactory.creatSuccessResult(
                LegacyGalleryHandoffVO.from(handoffs.require(contexts.resolveCurrent(workspaceId, "web"), id))));
    }
}
