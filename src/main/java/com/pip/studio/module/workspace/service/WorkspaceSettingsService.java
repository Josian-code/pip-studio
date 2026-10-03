package com.pip.studio.module.workspace.service;

import com.pip.studio.common.util.TextValues;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.material.model.dto.StyleLibraryItemDTO;
import com.pip.studio.module.material.service.StyleLibraryService;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.workspace.model.vo.SettingsOptionVO;
import com.pip.studio.module.workspace.model.vo.SettingsPayloadVO;
import com.pip.studio.module.workspace.model.vo.SettingsPersonaOptionVO;
import com.pip.studio.module.workspace.model.vo.SettingsStyleManifestVO;
import com.pip.studio.module.workspace.model.vo.SettingsStyleVO;
import com.pip.studio.module.material.model.dto.TemplateOptionDTO;
import com.pip.studio.module.material.service.TemplateOptionService;
import com.pip.studio.module.user.model.vo.UserShellAccountVO;
import com.pip.studio.module.user.service.UserAccountService;
import com.pip.studio.module.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 工作空间设置服务，负责设置页聚合数据。
 */
@Service
@RequiredArgsConstructor
public class WorkspaceSettingsService {

    private final UserService userService;
    private final PlatformAccountService platformAccountService;
    private final StyleLibraryService styleLibraryService;
    private final TemplateOptionService templateOptionService;
    private final UserAccountService userAccountService;

    /**
     * 构造设置页响应数据。
     *
     * @param userId    当前用户 ID
     * @param accountId 请求选中的账号 ID
     * @param mode      表单模式
     * @param includeAccounts 旧调用方是否需要全量账号；新版设置页从账号分页接口读取
     * @return 设置页响应数据
     */
    public SettingsPayloadVO settingsPayload(Long userId, Long accountId, String mode, boolean includeAccounts) {
        if (userId == null) {
            throw new BusinessException(Code.USER_NOT_FOUND);
        }
        userAccountService.recordCurrentDevice(userId);
        PlatformAccountShellDTO activeAccount = platformAccountService.activeShell(userId);
        PlatformAccountShellDTO selectedAccount = platformAccountService.selectedShell(userId, accountId, mode);
        Long activeAccountId = activeAccount == null ? null : activeAccount.getId();
        String accountFormMode = selectedAccount == null ? "new" : "edit";
        Long selectedAccountId = selectedAccount == null ? null : selectedAccount.getId();

        return SettingsPayloadVO.builder()
                .ok(true)
                .session(userService.buildSession(userId))
                .user(userAccountService.accountShellUser(userId))
                .account(toAccount(activeAccount))
                .selectedAccount(toAccount(selectedAccount))
                .selectedAccountId(selectedAccountId)
                .accountFormMode(accountFormMode)
                .accounts(includeAccounts ? toAccounts(platformAccountService.shellList(userId)) : List.of())
                .themes(toOptions(templateOptionService.themeOptions()))
                .personas(toPersonas(templateOptionService.personaOptions()))
                .styles(toStyles(styleLibraryService.listStyles(activeAccount == null ? null : activeAccount.getWorkspaceId(), activeAccountId)))
                .message("")
                .build();
    }

    private UserShellAccountVO toAccount(PlatformAccountShellDTO item) {
        if (item == null) {
            return null;
        }
        return UserShellAccountVO.builder()
                .id(item.getId())
                .platformKey(item.getPlatformKey())
                .platformLabel(item.getPlatformLabel())
                .name(item.getName())
                .externalAccountId(item.getExternalAccountId())
                .authStatus(item.getAuthStatus())
                .active(item.getActive())
                .topics(item.getTopics())
                .styleProfile(item.getStyleProfile())
                .writingPersona(item.getWritingPersona())
                .writingPersonaLabel(item.getWritingPersonaLabel())
                .defaultTheme(item.getDefaultTheme())
                .defaultThemeLabel(item.getDefaultThemeLabel())
                .audience(item.getAudience())
                .tone(item.getTone())
                .notes(item.getNotes())
                .stickerDefaultImageCount(item.getStickerDefaultImageCount())
                .stickerDefaultRatio(item.getStickerDefaultRatio())
                .stickerDefaultCaptionWords(item.getStickerDefaultCaptionWords())
                .stickerNotes(item.getStickerNotes())
                .wechatAuthor(item.getWechatAuthor())
                .wechatAppId(item.getWechatAppId())
                .wechatSecret(item.getWechatSecret())
                .build();
    }

    private List<UserShellAccountVO> toAccounts(List<PlatformAccountShellDTO> items) {
        List<UserShellAccountVO> result = new ArrayList<>();
        for (PlatformAccountShellDTO item : items) {
            UserShellAccountVO account = toAccount(item);
            if (account != null) {
                result.add(account);
            }
        }
        return result;
    }

    private List<SettingsOptionVO> toOptions(Collection<TemplateOptionDTO> items) {
        List<SettingsOptionVO> result = new ArrayList<>();
        if (items == null) {
            return result;
        }
        for (TemplateOptionDTO item : items) {
            if (item == null) {
                continue;
            }
            result.add(SettingsOptionVO.builder()
                    .name(text(item.getName()))
                    .label(text(item.getLabel()))
                    .value(text(item.getValue()))
                    .description(text(item.getDescription()))
                    .summary(text(item.getSummary()))
                    .colors(item.getColors() == null ? java.util.Map.of() : item.getColors())
                    .build());
        }
        return result;
    }

    private List<SettingsPersonaOptionVO> toPersonas(Collection<TemplateOptionDTO> items) {
        List<SettingsPersonaOptionVO> result = new ArrayList<>();
        if (items == null) {
            return result;
        }
        for (TemplateOptionDTO item : items) {
            if (item == null) {
                continue;
            }
            result.add(SettingsPersonaOptionVO.builder()
                    .name(text(item.getName()))
                    .label(text(item.getLabel()))
                    .value(text(item.getValue()))
                    .description(text(item.getDescription()))
                    .summary(text(item.getSummary()))
                    .voiceLabel(text(item.getVoiceLabel()))
                    .boundaryLabel(text(item.getBoundaryLabel()))
                    .openingLabel(text(item.getOpeningLabel()))
                    .dataLabel(text(item.getDataLabel()))
                    .rhythmLabel(text(item.getRhythmLabel()))
                    .closingLabel(text(item.getClosingLabel()))
                    .avoid(item.getAvoid() == null ? List.of() : item.getAvoid())
                    .build());
        }
        return result;
    }

    private List<SettingsStyleVO> toStyles(Collection<StyleLibraryItemDTO> items) {
        List<SettingsStyleVO> result = new ArrayList<>();
        if (items == null) {
            return result;
        }
        for (StyleLibraryItemDTO item : items) {
            if (item == null) {
                continue;
            }
            result.add(SettingsStyleVO.builder()
                    .id(item.getId())
                    .name(text(item.getName()))
                    .status(text(item.getStatus()))
                    .statusLabel(text(item.getStatusLabel()))
                    .sourceTypeLabel(text(item.getSourceTypeLabel()))
                    .themeKey(text(item.getThemeKey()))
                    .notes(text(item.getNotes()))
                    .sourceValue(text(item.getSourceValue()))
                    .updatedAt(text(item.getUpdatedAt()))
                    .previewKind(text(item.getPreviewKind()))
                    .previewKey(text(item.getPreviewKey()))
                    .description(text(item.getDescription()))
                    .templateType(text(item.getTemplateType()))
                    .manifest(new SettingsStyleManifestVO())
                    .sourceType(text(item.getSourceType()))
                    .build());
        }
        return result;
    }

    private String text(CharSequence value) {
        return TextValues.trimToEmpty(value);
    }

}
