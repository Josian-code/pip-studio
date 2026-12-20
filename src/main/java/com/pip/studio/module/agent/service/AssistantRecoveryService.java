package com.pip.studio.module.agent.service;

import com.pip.studio.module.agent.mapper.TbAgentTurnMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** 只读查看到期定位键。逐轮短事务处理，单条回执故障不影响后续任务。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AssistantRecoveryService {
    private final TbAgentTurnMapper turns;
    private final AssistantDispatchService dispatch;

    @Scheduled(fixedDelayString = "${pip-studio.assistant.recovery-ms:4000}", initialDelay = 4000)
    public void recover() {
        for (var id : turns.expiredTurns(System.currentTimeMillis())) {
            try {
                dispatch.reconcile(id);
            } catch (RuntimeException error) {
                log.warn("助手轮次 {} 暂未核实，类型 {}", id, error.getClass().getSimpleName());
            }
        }
    }
}
