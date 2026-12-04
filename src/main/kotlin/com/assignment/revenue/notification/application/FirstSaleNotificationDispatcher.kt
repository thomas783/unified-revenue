package com.assignment.revenue.notification.application

import com.assignment.revenue.notification.persistence.FirstSaleNotificationRepository
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Limit
import org.springframework.scheduling.annotation.Async
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

/**
 * 알림 대기 행을 콘솔로 내보낸다(docs/DESIGN_DECISIONS.md D-02). 메시지 큐 없이 두 경로로 깨운다.
 * - 적재 트랜잭션이 커밋되면, 그 트랜잭션이 만든 행을 별도 스레드에서 바로 출력한다. 롤백되거나 재시도로 버려진 시도는 이벤트가 오지 않는다.
 * - 커밋 직후 프로세스가 멈춰 리스너가 놓친 행은 주기 조회가 출력한다. 애플리케이션이 시작할 때도 한 번 돈다.
 * 첫 매출 판정은 적재 트랜잭션의 유일 제약이 이미 했으므로, 여기서는 출력만 한다.
 */
@Component
class FirstSaleNotificationDispatcher(
    private val firstSaleNotificationRepository: FirstSaleNotificationRepository,
    private val firstSaleNotificationPrinter: FirstSaleNotificationPrinter,
) {

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun onEnqueued(event: FirstSaleNotificationsEnqueuedEvent) {
        dispatch(event.notificationIds)
    }

    @Scheduled(fixedDelayString = "\${notification.dispatcher.poll-interval}")
    fun dispatchPending() {
        var printed = 0
        for (round in 1..MAX_POLL_ROUNDS) {
            val ids = firstSaleNotificationRepository.findPendingIds(Limit.of(POLL_BATCH_SIZE))
            printed += dispatch(ids)
            if (ids.size < POLL_BATCH_SIZE) break
        }
        // 커밋 직후 출력이 놓친 행을 주기 조회가 출력했다는 신호다. 평소에는 0건이라 남지 않는다.
        if (printed > 0) log.info("Printed pending first-sale notifications by polling: count={}", printed)
    }

    /** 출력한 행 수를 돌려준다. 다른 스레드가 이미 잡았거나 출력한 행은 세지 않는다. */
    private fun dispatch(ids: List<Long>): Int {
        var printed = 0
        for (id in ids) {
            try {
                if (firstSaleNotificationPrinter.printIfPending(id)) printed++
            } catch (e: Exception) {
                // 출력 기록이 남지 않았으므로 다음 주기 조회가 다시 시도한다.
                log.warn("Failed to print first-sale notification: id={}", id, e)
            }
        }
        return printed
    }

    companion object {
        private const val POLL_BATCH_SIZE = 500
        private const val MAX_POLL_ROUNDS = 20
        private val log = LoggerFactory.getLogger(FirstSaleNotificationDispatcher::class.java)
    }
}
