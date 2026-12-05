package com.assignment.revenue.notification.application

import com.assignment.revenue.common.MetricNames
import com.assignment.revenue.common.MetricTags
import com.assignment.revenue.notification.domain.FirstSaleSkipReason
import com.assignment.revenue.notification.persistence.FirstSaleNotificationInsertRepository
import com.assignment.revenue.notification.persistence.FirstSaleNotificationRepository
import com.assignment.revenue.notification.persistence.dto.NotificationRow
import com.assignment.revenue.revenue.application.ingest.ApprovalsStoredEvent
import com.assignment.revenue.revenue.domain.RevenueRecord
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.context.ApplicationEventPublisher
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener
import tools.jackson.databind.json.JsonMapper
import java.time.Clock
import java.time.LocalDate

/**
 * 새로 저장된 승인 가운데 첫 매출 알림 대상을 알림 대기 행으로 넣는다(docs/SPEC_DECISIONS.md S-03, S-12).
 * 적재 트랜잭션 안에서 동기로 받으므로, 알림 대기 행은 매출 행과 함께 커밋되거나 함께 롤백된다(트랜잭셔널 아웃박스).
 * 트랜잭션 밖에서 불리면(예: 리스너를 비동기로 바꾸면) 이 보장이 깨지므로 MANDATORY로 막는다.
 */
@Component
class FirstSaleNotificationEnqueuer(
    private val firstSaleNotificationInsertRepository: FirstSaleNotificationInsertRepository,
    private val firstSaleNotificationRepository: FirstSaleNotificationRepository,
    private val firstSaleNotificationPayloadFactory: FirstSaleNotificationPayloadFactory,
    private val jsonMapper: JsonMapper,
    private val clock: Clock,
    private val applicationEventPublisher: ApplicationEventPublisher,
    private val meterRegistry: MeterRegistry,
) {

    /**
     * 금액이 양수이고 영업일이 오늘이며 채널이 첫 매출 대상인 승인 가운데, 아직 알림 대기 행이 없는 사업장의 것을 후보로 넘긴다.
     * 같은 키의 취소 행이 있는 후보를 거른 뒤 사업장·영업일마다 요청 배열 순서상 첫 건을 고르는 일은 SQL이 한다.
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    fun enqueue(event: ApprovalsStoredEvent) {
        val today = LocalDate.now(clock)
        val approvalsBySkipReason = event.approvals.groupBy { skipReasonOf(it.record, today) }
        val skippedCounts = approvalsBySkipReason.mapNotNull { (reason, approvals) -> reason?.let { it to approvals.size } }.toMap()
        if (skippedCounts.isNotEmpty()) {
            applicationEventPublisher.publishEvent(FirstSaleApprovalsSkippedEvent(skippedCounts))
        }
        val candidates = approvalsBySkipReason[null].orEmpty()
        if (candidates.isEmpty()) return
        // 이미 알림 대기 행이 있는 사업장은 INSERT의 유일 제약이 어차피 건너뛰므로, 상호명 조회와 문구 생성 전에 뺀다.
        // 하루 중 대부분의 승인은 이미 알린 사업장의 것이라, 평소에는 조회 한 번으로 끝나 적재 트랜잭션이 짧아진다.
        // 아직 커밋되지 않은 다른 트랜잭션의 행은 보이지 않지만, 그런 사업장은 후보로 남아 INSERT의 유일 제약이 가른다.
        val notified = firstSaleNotificationRepository
            .findNotifiedBusinessIds(today, candidates.map { it.record.businessId }.toSet())
            .toSet()
        val unnotified = candidates.filter { it.record.businessId !in notified }
        if (unnotified.isEmpty()) return
        val payloads = firstSaleNotificationPayloadFactory.create(unnotified.map { it.record })
        val rows = unnotified.map {
            NotificationRow(
                businessId = it.record.businessId,
                businessDate = it.record.businessDate,
                revenueId = it.revenueId,
                key = it.record.key,
                requestIndex = it.record.index,
                payloadJson = jsonMapper.writeValueAsString(payloads.getValue(it.record)),
            )
        }
        val ids = firstSaleNotificationInsertRepository.insertNotifications(rows)
        if (ids.isNotEmpty()) {
            // 출력 리스너는 커밋된 뒤에만 받으므로, 롤백되거나 재시도로 버려진 시도의 알림은 출력되지 않는다.
            applicationEventPublisher.publishEvent(FirstSaleNotificationsEnqueuedEvent(ids))
        }
    }

    /** 커밋된 알림 대기 행만 센다. 롤백되거나 재시도로 버려진 시도의 행은 세지 않는다. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun countEnqueued(event: FirstSaleNotificationsEnqueuedEvent) {
        meterRegistry.counter(MetricNames.NOTIFICATIONS_ENQUEUED).increment(event.notificationIds.size.toDouble())
    }

    /** 커밋된 승인 가운데 후보가 되지 못한 것을 이유별로 센다. countEnqueued와 같은 이유로 커밋된 뒤에만 센다. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun countSkipped(event: FirstSaleApprovalsSkippedEvent) {
        event.skippedCounts.forEach { (reason, count) ->
            meterRegistry.counter(MetricNames.NOTIFICATIONS_SKIPPED, MetricTags.REASON, reason.tag).increment(count.toDouble())
        }
    }

    /** 첫 매출 알림 후보가 아닌 이유를 돌려주고, 후보이면 null이다. */
    private fun skipReasonOf(record: RevenueRecord, today: LocalDate): FirstSaleSkipReason? = when {
        record.amount <= 0 -> FirstSaleSkipReason.NON_POSITIVE_AMOUNT
        record.businessDate != today -> FirstSaleSkipReason.NOT_TODAY
        !record.detail.firstSaleEligible -> FirstSaleSkipReason.NOT_ELIGIBLE
        else -> null
    }
}
