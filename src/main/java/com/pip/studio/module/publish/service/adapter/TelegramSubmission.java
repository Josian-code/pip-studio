package com.pip.studio.module.publish.service.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.service.TelegramChannelCredentialService;
import com.pip.studio.module.external.publish.telegram.client.TelegramBotClient;
import com.pip.studio.module.external.publish.telegram.model.dto.TelegramPhoto;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;

import java.util.List;

/** 两种频道投递都在上传前重新核对账号、授权及存储版本，回执只记录平台消息编号。 */
record TelegramSubmission(ObjectMapper mapper, TelegramBotClient bot, TelegramChannelCredentialService credentials) {
    PublishDeliveryResultDTO submit(PublishDeliveryRequestDTO request, List<TelegramPhoto> photos,
            String text, Runnable beforeCall, Runnable beforeEffect) throws InterruptedException {
        var context = WorkspaceRequestContext.builder().workspaceId(request.workspaceId())
                .operatorUserId(request.operatorUserId()).requestSource("job").build();
        var account = credentials.require(context, request.platformAccountId(), request.identityVersion());
        Runnable guard = () -> {
            var current = credentials.require(context, request.platformAccountId(), request.identityVersion());
            if (!account.equals(current)) throw new BusinessException(Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
            beforeEffect.run();
        };
        var sent = photos.isEmpty() ? bot.sendText(account, text, beforeCall, guard)
                : bot.send(account, photos, text, beforeCall, guard);
        if (sent.rejected()) return new PublishDeliveryResultDTO(false, false, "submit",
                "Telegram 拒绝了本次发送，请检查频道权限和内容要求", null, "{\"accepted\":false}");
        var evidence = mapper.createObjectNode().put("accepted", true);
        evidence.set("messageIds", mapper.valueToTree(sent.messageIds()));
        return new PublishDeliveryResultDTO(true, false, "submit", "Telegram 频道已接收",
                String.valueOf(sent.messageIds().getFirst()), evidence.toString());
    }
}
