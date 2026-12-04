package com.assignment.revenue.revenue.application.deposit

import com.assignment.revenue.calendar.domain.BusinessDayCalendar
import com.assignment.revenue.calendar.persistence.HolidayRepository
import com.assignment.revenue.common.MetricNames
import com.assignment.revenue.common.MetricTags
import com.assignment.revenue.revenue.persistence.DepositTargetEntity
import com.assignment.revenue.revenue.persistence.DepositTargetRepository
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.OffsetDateTime

/**
 * 원본을 먼저 커밋한 매출과 취소에 입금예정일(business_date 기준 +2 영업일)을 채운다(docs/DESIGN_DECISIONS.md D-01, docs/SPEC_DECISIONS.md S-06~S-08).
 * 묶음 하나가 트랜잭션 하나다. 알림 경로와 분리되어 있으므로 이 작업이 느려도 첫 매출 알림은 늦어지지 않는다.
 */
@Component
class DepositDateEnricher(
    private val depositTargetRepository: DepositTargetRepository,
    private val holidayRepository: HolidayRepository,
    private val depositEnrichmentProperties: DepositEnrichmentProperties,
    private val meterRegistry: MeterRegistry,
    private val clock: Clock,
) {

    /** afterId보다 큰 id의 PENDING 행을 한 묶음 잠가 입금예정일을 채운다. 처리한 행의 id를 오름차순으로 돌려준다. */
    @Transactional
    fun enrichBatch(afterId: Long): List<Long> {
        val targets = depositTargetRepository.findPendingForUpdate(afterId, Limit.of(depositEnrichmentProperties.batchSize))
        if (targets.isEmpty()) return emptyList()
        val calendar = BusinessDayCalendar(holidayRepository.findAll().map { it.holidayDate }.toSet())
        val calculatedAt = OffsetDateTime.now(clock)
        targets.forEach { it.recordDepositDate(calendar.plusBusinessDays(it.businessDate, DEPOSIT_BUSINESS_DAYS), calculatedAt) }
        // 바뀐 엔티티는 커밋할 때 배치 UPDATE로 반영된다. 그 전에 지연을 넣어 느린 저장을 재현한다.
        val delay = depositEnrichmentProperties.simulatedDelay
        if (!delay.isZero) Thread.sleep(delay)
        record(targets)
        return targets.map { it.id }
    }

    /** 계산한 행을 상태(승인, 취소)별로 센다. */
    private fun record(targets: List<DepositTargetEntity>) {
        targets.groupingBy { it.status }.eachCount().forEach { (status, count) ->
            meterRegistry.counter(MetricNames.DEPOSIT_DATES_CALCULATED, MetricTags.STATUS, status.name).increment(count.toDouble())
        }
    }

    companion object {
        /** 과제 §1 목표 4: 이 프로젝트의 입금예정일은 +2 영업일이다. */
        const val DEPOSIT_BUSINESS_DAYS = 2
    }
}
