package com.assignment.revenue.deposit.application

import com.assignment.revenue.deposit.domain.BusinessDayCalendar
import com.assignment.revenue.deposit.domain.DepositDateResult
import com.assignment.revenue.deposit.persistence.DepositTargetRepository
import com.assignment.revenue.deposit.persistence.HolidayRepository
import com.assignment.revenue.record.persistence.RevenueEntity
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate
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

    /** PENDING 행을 한 묶음 잠가 입금예정일을 채운다. 처리한 행 수를 돌려준다. */
    @Transactional
    fun enrichBatch(): Int {
        val targets = depositTargetRepository.findPendingForUpdate(Limit.of(depositEnrichmentProperties.batchSize))
        if (targets.isEmpty()) return 0
        val holidays = findHolidays()
        val calendar = BusinessDayCalendar(holidays, loadedYears(holidays))
        val calculatedAt = OffsetDateTime.now(clock)
        val results = targets.associateWith { target ->
            calendar.plusBusinessDays(target.businessDate, DEPOSIT_BUSINESS_DAYS).also { result ->
                when (result) {
                    is DepositDateResult.Calculated -> target.recordDepositDate(result.depositDate, calculatedAt)
                    is DepositDateResult.WaitingCalendar -> target.recordWaitingCalendar(result.year)
                }
            }
        }
        // 바뀐 엔티티는 커밋할 때 배치 UPDATE로 반영된다. 그 전에 지연을 넣어 느린 저장을 재현한다.
        val delay = depositEnrichmentProperties.simulatedDelay
        if (!delay.isZero) Thread.sleep(delay)
        record(results)
        return targets.size
    }

    /** 공휴일이 새로 적재된 연도를 기다리던 행을 PENDING으로 되돌린다(docs/ERD.md E-11). */
    @Transactional
    fun requeueWaiting(): Int {
        val years = loadedYears(findHolidays())
        if (years.isEmpty()) return 0
        val waiting = depositTargetRepository.findWaitingCalendarForUpdate(years, Limit.of(depositEnrichmentProperties.batchSize))
        waiting.forEach { it.requeueDeposit() }
        return waiting.size
    }

    private fun findHolidays(): Set<LocalDate> = holidayRepository.findAll().mapTo(HashSet()) { it.holidayDate }

    /** 공휴일 행이 하나라도 있는 연도. 1월 1일은 매년 공휴일이므로 적재된 연도에는 행이 반드시 있다(docs/ERD.md 3.5절). */
    private fun loadedYears(holidays: Set<LocalDate>): Set<Int> = holidays.mapTo(HashSet()) { it.year }

    /** 행의 상태(승인, 취소)와 결과별로 센다. 공휴일을 기다리는 연도는 경고로 남긴다. */
    private fun record(results: Map<RevenueEntity, DepositDateResult>) {
        results.entries.groupingBy { (target, result) -> target.status to resultTag(result) }.eachCount()
            .forEach { (tags, count) ->
                meterRegistry.counter("deposit.dates.calculated", "status", tags.first.name, "result", tags.second)
                    .increment(count.toDouble())
            }
        results.values.filterIsInstance<DepositDateResult.WaitingCalendar>().groupingBy { it.year }.eachCount()
            .forEach { (year, count) ->
                // 다음 연도 공휴일을 연말 전에 넣어야 한다는 신호다(docs/ERD.md 3.5절).
                log.warn("Holiday calendar not loaded: year={}, waitingRows={}", year, count)
            }
    }

    private fun resultTag(result: DepositDateResult): String = when (result) {
        is DepositDateResult.Calculated -> "done"
        is DepositDateResult.WaitingCalendar -> "waiting_calendar"
    }

    companion object {
        /** 과제 §1 목표 4: 이 프로젝트의 입금예정일은 +2 영업일이다. */
        const val DEPOSIT_BUSINESS_DAYS = 2
        private val log = LoggerFactory.getLogger(DepositDateEnricher::class.java)
    }
}
