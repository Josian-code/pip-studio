package com.pip.studio.module.inspiration.service.collect;

import com.pip.studio.module.inspiration.model.dto.HotspotDiscoveredDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

/**
 * 热点发现事件发布边界。
 */
@Service
@Slf4j
public class HotspotDiscoveryEventPublisher {

    private final ApplicationEventPublisher applicationEventPublisher;

    public HotspotDiscoveryEventPublisher(ApplicationEventPublisher applicationEventPublisher) {
        this.applicationEventPublisher = applicationEventPublisher;
    }

    /**
     * 在当前事务提交后发布发现事件；没有事务时立即发布。
     * 监听器失败只记录日志，不回滚已经成功的热点事实。
     *
     * @param events 已完成持久化的发现事件
     */
    public void publishAfterCommit(List<HotspotDiscoveredDTO> events) {
        List<HotspotDiscoveredDTO> safeEvents = events == null
                ? List.of()
                : events.stream().filter(event -> event != null).toList();
        if (safeEvents.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            publishSafely(safeEvents);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                publishSafely(safeEvents);
            }
        });
    }

    private void publishSafely(List<HotspotDiscoveredDTO> events) {
        for (HotspotDiscoveredDTO event : events) {
            try {
                applicationEventPublisher.publishEvent(event);
            } catch (Exception ex) {
                log.error(
                        "热点发现事件发布失败，事实已提交，discoveryId={}, channelItemId={}",
                        event.discoveryId(),
                        event.channelItemId(),
                        ex
                );
            }
        }
    }
}
