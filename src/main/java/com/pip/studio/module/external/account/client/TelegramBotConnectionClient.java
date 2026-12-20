package com.pip.studio.module.external.account.client;

import com.pip.studio.module.external.account.model.dto.AccountConnectionProductDescriptionDTO;
import com.pip.studio.module.external.account.model.dto.AccountConnectionVerificationDTO;
import com.pip.studio.module.external.account.model.dto.ConnectionCredentialRequest;
import com.pip.studio.module.external.publish.telegram.client.TelegramBotClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/** 权限来自实际频道管理员检查。有效期是本站允许复用检查的窗口，发送前仍须实时复查。 */
@Component
@RequiredArgsConstructor
public final class TelegramBotConnectionClient implements AccountConnectionClient {
    public static final String PLATFORM = "telegram";
    public static final String STRATEGY = "telegram_bot";
    public static final String CREDENTIAL_TYPE = "telegram_bot_token";
    public static final String SCOPE = "can_post_messages";
    private static final Duration CHECK_WINDOW = Duration.ofHours(24);
    private final TelegramBotClient client;

    @Override
    public String strategyKey() { return STRATEGY; }

    @Override
    public Set<String> platformKeys() { return Set.of(PLATFORM); }

    @Override
    public String credentialType() { return CREDENTIAL_TYPE; }

    @Override
    public boolean supportsManualSecret() { return true; }

    @Override
    public AccountConnectionProductDescriptionDTO productDescription() {
        var common = AccountConnectionProductDescriptionDTO.generic();
        return new AccountConnectionProductDescriptionDTO("Telegram 频道机器人",
                "将机器人设为该频道的管理员并授予发布消息权限，然后填写数字频道 ID 和 Bot Token。",
                "数字频道 ID", "Bot Token", common.supportedOperations(),
                "检查机器人身份、目标频道及发布权限。检查结果保留 24 小时，发送前会再次核实。",
                common.disconnectMeaning());
    }

    @Override
    public AccountConnectionVerificationDTO verify(ConnectionCredentialRequest request) throws InterruptedException {
        client.checkChannel(request, () -> {});
        var checked = Instant.now();
        var expires = checked.plus(CHECK_WINDOW);
        return new AccountConnectionVerificationDTO(request.externalIdentity(), checked, expires, true,
                List.of(SCOPE), expires);
    }
}
