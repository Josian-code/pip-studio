package com.pip.studio.common.rest;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

/**
 * 为 JDK 标准字节响应订阅器增加体量上限，不另建 HTTP 客户端或 JSON 解析器。
 * JDK 21 的 ofByteArray 无大小上限，ofInputStream 又把正文读取移出了请求完成边界，
 * 因此在标准订阅器前只增加计数和超限取消；整次请求截止时间仍由调用方控制。
 */
public final class BoundedResponseBody {
    private BoundedResponseBody() {
    }

    /**
     * 创建有界字节响应处理器，超限时取消网络订阅并让请求失败。
     *
     * @param maximumBytes 最大响应字节数，必须为正
     * @return 委托 JDK 标准订阅器的处理器，不记录任何响应正文
     */
    public static HttpResponse.BodyHandler<byte[]> bytes(int maximumBytes) {
        if (maximumBytes <= 0) {
            throw new IllegalArgumentException("响应字节上限必须大于零");
        }
        return info -> new LimitedSubscriber(maximumBytes);
    }

    private static final class LimitedSubscriber implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private final int maximumBytes;
        private Flow.Subscription subscription;
        private long receivedBytes;
        private boolean terminated;

        private LimitedSubscriber(int maximumBytes) {
            this.maximumBytes = maximumBytes;
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return delegate.getBody();
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            delegate.onSubscribe(subscription);
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            if (terminated) {
                return;
            }
            for (ByteBuffer buffer : buffers) {
                receivedBytes += buffer.remaining();
                if (receivedBytes > maximumBytes) {
                    terminated = true;
                    subscription.cancel();
                    delegate.onError(new IOException("外部响应超过大小上限"));
                    return;
                }
            }
            delegate.onNext(buffers);
        }

        @Override
        public void onError(Throwable throwable) {
            if (!terminated) {
                terminated = true;
                delegate.onError(throwable);
            }
        }

        @Override
        public void onComplete() {
            if (!terminated) {
                terminated = true;
                delegate.onComplete();
            }
        }
    }
}
