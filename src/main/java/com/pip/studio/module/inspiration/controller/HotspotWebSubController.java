package com.pip.studio.module.inspiration.controller;

import com.pip.studio.module.inspiration.service.websub.HotspotWebSubCallbackService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/**
 * WebSub hub 匿名验证和通知回调接口。
 */
@RestController
@RequestMapping("/inspiration/hotspot/websub/callback")
@RequiredArgsConstructor
public class HotspotWebSubController {

    private final HotspotWebSubCallbackService callbackService;

    /**
     * hub 订阅、续期和取消验证。
     */
    @GetMapping(produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> verify(
            @RequestParam String callbackKey,
            @RequestParam(name = "hub.mode", required = false) String mode,
            @RequestParam(name = "hub.topic", required = false) String topic,
            @RequestParam(name = "hub.challenge", required = false) String challenge,
            @RequestParam(name = "hub.lease_seconds", required = false) Integer leaseSeconds,
            @RequestParam(name = "hub.reason", required = false) String reason
    ) {
        HotspotWebSubCallbackService.VerificationResult result = callbackService.verify(
                callbackKey,
                mode,
                topic,
                challenge,
                leaseSeconds,
                reason
        );
        return ResponseEntity.status(result.statusCode())
                .contentType(MediaType.TEXT_PLAIN)
                .body(result.responseBody());
    }

    /**
     * hub 内容通知。正文只用于签名与重放摘要，实际内容仍由统一 Feed 采集链路权威获取。
     */
    @PostMapping
    public ResponseEntity<Void> callback(
            @RequestParam String callbackKey,
            HttpServletRequest request
    ) throws IOException {
        int maxBodyBytes = callbackService.maxBodyBytes();
        long contentLength = request.getContentLengthLong();
        if (contentLength > maxBodyBytes) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        }
        byte[] body = request.getInputStream().readNBytes(maxBodyBytes + 1);
        if (body.length > maxBodyBytes) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        }
        HotspotWebSubCallbackService.CallbackResult result = callbackService.acceptNotification(
                callbackKey,
                body,
                request.getHeader("X-Hub-Signature-256"),
                request.getHeader("X-Hub-Signature")
        );
        return ResponseEntity.status(result.statusCode()).build();
    }
}
