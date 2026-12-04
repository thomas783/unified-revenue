package com.assignment.revenue.revenue.application.deposit

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * 입금예정일 보강을 주기적으로 돌린다. 주기마다 PENDING 행이 남지 않을 때까지 묶음을 처리한다(한 주기에 최대 MAX_ROUNDS 묶음). 인스턴스가 여러 개여도 행 잠금으로 나눠 가져간다.
 */
@Component
class DepositDateScheduler(
    private val depositDateEnricher: DepositDateEnricher,
    private val depositEnrichmentProperties: DepositEnrichmentProperties,
) {

    @Scheduled(fixedDelayString = "\${deposit.enrichment.poll-interval}")
    fun enrichPending() {
        if (!depositEnrichmentProperties.enabled) return
        // 묶음이 가득 차 있으면 다음 묶음을 처리한다. 덜 찬 묶음이나 실패(null)에서 멈추고, 그때까지 처리한 행 수를 더한다.
        val processed = generateSequence(::enrichBatchOrNull) { previous ->
            if (previous < depositEnrichmentProperties.batchSize) null else enrichBatchOrNull()
        }.take(MAX_ROUNDS).sum()
        // 처리한 행이 있을 때만 남긴다.
        if (processed > 0) log.info("Enriched deposit dates: rows={}", processed)
    }

    /** 묶음 하나를 처리한 행 수. 실패하면 null이다. 처리하지 못한 행은 PENDING으로 남으므로 다음 주기에 다시 시도한다. */
    private fun enrichBatchOrNull(): Int? =
        runCatching { depositDateEnricher.enrichBatch() }
            .onFailure { log.warn("Deposit date enrichment failed", it) }
            .getOrNull()

    companion object {
        private const val MAX_ROUNDS = 100
        private val log = LoggerFactory.getLogger(DepositDateScheduler::class.java)
    }
}
