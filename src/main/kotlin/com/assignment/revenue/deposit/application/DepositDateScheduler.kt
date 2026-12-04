package com.assignment.revenue.deposit.application

import com.assignment.revenue.deposit.persistence.DepositTable
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * 입금예정일 보강을 주기적으로 돌린다. 주기마다 공휴일이 생긴 연도의 대기 행을 되돌린 뒤, PENDING 행이 남지 않을 때까지
 * 묶음을 처리한다(한 주기에 최대 MAX_ROUNDS 묶음). 인스턴스가 여러 개여도 행 잠금으로 나눠 가져간다.
 */
@Component
class DepositDateScheduler(
    private val depositDateEnricher: DepositDateEnricher,
    private val depositEnrichmentProperties: DepositEnrichmentProperties,
) {

    @Scheduled(fixedDelayString = "\${deposit.enrichment.poll-interval}")
    fun enrichPending() {
        if (!depositEnrichmentProperties.enabled) return
        for (table in DepositTable.entries) {
            var processed = 0
            try {
                depositDateEnricher.requeueWaiting(table)
                for (round in 1..MAX_ROUNDS) {
                    val count = depositDateEnricher.enrichBatch(table)
                    processed += count
                    if (count < depositEnrichmentProperties.batchSize) break
                }
            } catch (e: Exception) {
                // 처리하지 못한 행은 PENDING으로 남으므로 다음 주기에 다시 시도한다.
                log.warn("Deposit date enrichment failed: table={}", table.tableName, e)
            }
            // 처리한 행이 있을 때만 남긴다. 공휴일을 기다리는 행도 세며, 그 연도는 DepositDateEnricher가 경고로 따로 남긴다.
            if (processed > 0) log.info("Enriched deposit dates: table={}, rows={}", table.tableName, processed)
        }
    }

    companion object {
        private const val MAX_ROUNDS = 100
        private val log = LoggerFactory.getLogger(DepositDateScheduler::class.java)
    }
}
