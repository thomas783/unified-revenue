package com.assignment.revenue.notification.application

import com.assignment.revenue.common.MetricNames
import com.assignment.revenue.common.MetricTags
import com.assignment.revenue.notification.domain.FirstSaleNotificationPayload
import com.assignment.revenue.notification.persistence.FirstSaleNotificationRepository
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.readValue
import java.time.Duration

/**
 * 알림 대기 행 하나를 출력한다(docs/DESIGN_DECISIONS.md D-02).
 * 행을 잠근 트랜잭션 안에서 출력 시각을 기록하고 출력하므로, 리스너와 주기 조회가 같은 행을 동시에 잡아도 한 번만 출력한다.
 * 출력한 뒤 커밋이 실패하거나 커밋하기 전에 프로세스가 멈추면 출력 기록이 없으므로 그 행은 다시 출력된다(유일하게 남는 중복 구간).
 */
@Component
class FirstSaleNotificationPrinter(
    private val firstSaleNotificationRepository: FirstSaleNotificationRepository,
    private val notificationOutput: NotificationOutput,
    private val jsonMapper: JsonMapper,
    private val meterRegistry: MeterRegistry,
) {
    private val latencyFromStored: Timer = Timer.builder(MetricNames.NOTIFICATION_LATENCY)
        .description("Time from storing the revenue row (created_at) to printing its first-sale notification")
        .publishPercentileHistogram()
        .register(meterRegistry)

    private val latencyFromReceived: Timer = Timer.builder(MetricNames.NOTIFICATION_LATENCY_FROM_RECEIVED)
        .description("Time from receiving the ingest request (received_at) to printing its first-sale notification")
        .publishPercentileHistogram()
        .register(meterRegistry)

    /** 출력했으면 true, 이미 출력되었거나 다른 트랜잭션이 잡고 있으면 false다. */
    @Transactional
    fun printIfPending(id: Long): Boolean {
        val notification = firstSaleNotificationRepository.findPendingForUpdate(id) ?: return false
        val payload = jsonMapper.readValue<FirstSaleNotificationPayload>(notification.payload)
        // DB 작업을 출력보다 먼저 한다. 출력한 뒤에 기록이 실패하면 롤백되어 같은 알림을 다시 출력하게 되기 때문이다.
        firstSaleNotificationRepository.markPrinted(id)
        val printed = firstSaleNotificationRepository.findPrinted(id)
        notificationOutput.print(id.toString(), payload.toMessage())
        latencyFromStored.record(Duration.between(printed.storedAt, printed.printedAt))
        latencyFromReceived.record(Duration.between(printed.receivedAt, printed.printedAt))
        // 과제 §4 관측성: 채널(revenue_type)별 알림 출력 건수(docs/DESIGN_DECISIONS.md D-06).
        meterRegistry.counter(MetricNames.NOTIFICATIONS_PRINTED, MetricTags.REVENUE_TYPE, printed.revenueType.name).increment()
        return true
    }
}
