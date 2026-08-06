package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.model.dto.HotspotDiscoveredDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class HotspotDiscoveryEventPublisherTest {

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void publishesOnlyAfterTransactionCommit() {
        ApplicationEventPublisher applicationPublisher = mock(ApplicationEventPublisher.class);
        HotspotDiscoveryEventPublisher publisher = new HotspotDiscoveryEventPublisher(applicationPublisher);
        TransactionSynchronizationManager.initSynchronization();

        HotspotDiscoveredDTO event = event("discovery-1");
        publisher.publishAfterCommit(List.of(event));

        verify(applicationPublisher, never()).publishEvent(any(Object.class));
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);
        verify(applicationPublisher).publishEvent(event);
    }

    @Test
    void doesNotPublishWhenTransactionRollsBack() {
        ApplicationEventPublisher applicationPublisher = mock(ApplicationEventPublisher.class);
        HotspotDiscoveryEventPublisher publisher = new HotspotDiscoveryEventPublisher(applicationPublisher);
        TransactionSynchronizationManager.initSynchronization();

        publisher.publishAfterCommit(List.of(event("discovery-2")));
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(synchronization ->
                        synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(applicationPublisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void listenerFailureDoesNotEscapeOrStopRemainingEvents() {
        ApplicationEventPublisher applicationPublisher = mock(ApplicationEventPublisher.class);
        HotspotDiscoveryEventPublisher publisher = new HotspotDiscoveryEventPublisher(applicationPublisher);
        HotspotDiscoveredDTO first = event("discovery-3");
        HotspotDiscoveredDTO second = event("discovery-4");
        doThrow(new IllegalStateException("listener failed"))
                .when(applicationPublisher)
                .publishEvent(first);

        assertThatCode(() -> publisher.publishAfterCommit(List.of(first, second)))
                .doesNotThrowAnyException();

        verify(applicationPublisher).publishEvent(first);
        verify(applicationPublisher).publishEvent(second);
        verify(applicationPublisher, times(2)).publishEvent(any(Object.class));
    }

    private HotspotDiscoveredDTO event(String discoveryId) {
        LocalDateTime now = LocalDateTime.of(2026, 7, 15, 12, 0);
        return new HotspotDiscoveredDTO(
                discoveryId,
                101L,
                201L,
                301L,
                401L,
                501L,
                601L,
                "热点标题",
                "热点摘要",
                "https://example.com/source",
                "https://example.com/canonical",
                now.minusHours(1),
                now,
                now.minusMinutes(30),
                "created",
                true,
                "digest",
                "[]",
                "{}",
                "feed-summary"
        );
    }
}
