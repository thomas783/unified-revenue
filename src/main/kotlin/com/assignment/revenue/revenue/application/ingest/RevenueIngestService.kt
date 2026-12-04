package com.assignment.revenue.revenue.application.ingest

import com.assignment.revenue.common.MetricNames
import com.assignment.revenue.common.MetricTags
import com.assignment.revenue.revenue.application.ingest.dto.IngestResult
import com.assignment.revenue.revenue.application.ingest.dto.ParseResult
import com.assignment.revenue.revenue.application.ingest.dto.RecordOutcome
import com.assignment.revenue.revenue.application.ingest.dto.StoreResult
import com.assignment.revenue.revenue.domain.RevenueRecord
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.stereotype.Service
import tools.jackson.databind.JsonNode
import java.time.Clock
import java.time.OffsetDateTime

/**
 * 표준 포맷 매출 레코드를 적재한다(docs/DESIGN_DECISIONS.md D-05).
 *
 * 레코드를 검증하고, 통과한 레코드를 RevenueIngestWriter로 저장한 뒤 지표를 남긴다.
 * 저장이 데드락이나 직렬화 오류로 실패하면 다시 부른다. 재시도마다 새 트랜잭션이 열려야 하므로
 * 이 클래스에는 트랜잭션을 걸지 않는다.
 */
@Service
class RevenueIngestService(
    private val revenueRecordParser: RevenueRecordParser,
    private val revenueIngestWriter: RevenueIngestWriter,
    private val meterRegistry: MeterRegistry,
    private val clock: Clock,
) {

    fun ingest(body: JsonNode): List<RecordOutcome> {
        if (!body.isArray) throw InvalidIngestRequestException("요청 본문은 매출 레코드의 JSON 배열이어야 합니다.")
        if (body.size() > MAX_RECORDS) {
            throw InvalidIngestRequestException("한 요청에는 매출 레코드를 최대 ${MAX_RECORDS}건까지 보낼 수 있습니다.")
        }
        val receivedAt = OffsetDateTime.now(clock)
        val parsed = (0 until body.size()).map { revenueRecordParser.parse(it, body.get(it)) }
        val invalid = parsed.filterIsInstance<ParseResult.Invalid>().map {
            RecordOutcome(it.index, it.source, it.sourceTxnId, null, IngestResult.INVALID, it.reason)
        }
        val stored = storeWithRetry(parsed.filterIsInstance<ParseResult.Valid>().map { it.record }, receivedAt)

        val outcomes = (invalid + stored.outcomes).sortedBy { it.index }
        recordMetrics(outcomes, stored.notificationsCreated)
        return outcomes
    }

    private fun storeWithRetry(records: List<RevenueRecord>, receivedAt: OffsetDateTime): StoreResult {
        var lastFailure: PessimisticLockingFailureException? = null
        repeat(MAX_ATTEMPTS) { attempt ->
            try {
                return revenueIngestWriter.store(records, receivedAt)
            } catch (e: PessimisticLockingFailureException) {
                lastFailure = e
                // 키 순서를 지키면 적재끼리는 데드락이 나지 않아야 하므로, 이 값이 늘면 잠금 순서를 다시 본다.
                meterRegistry.counter(MetricNames.INGEST_RETRIES).increment()
                log.warn("Ingest transaction hit a lock conflict: attempt={}, maxAttempts={}", attempt + 1, MAX_ATTEMPTS)
            }
        }
        throw IngestRetryExhaustedException(checkNotNull(lastFailure))
    }

    private fun recordMetrics(outcomes: List<RecordOutcome>, notificationsCreated: Int) {
        outcomes
            .groupingBy { (it.revenueType?.name ?: MetricTags.UNKNOWN) to it.result }
            .eachCount()
            .forEach { (key, count) ->
                meterRegistry.counter(
                    MetricNames.INGEST_RECORDS,
                    MetricTags.REVENUE_TYPE, key.first,
                    MetricTags.RESULT, key.second.name.lowercase(),
                ).increment(count.toDouble())
            }
        meterRegistry.counter(MetricNames.NOTIFICATIONS_ENQUEUED).increment(notificationsCreated.toDouble())
    }

    companion object {
        const val MAX_RECORDS = 1_000
        const val MAX_ATTEMPTS = 3
        private val log = LoggerFactory.getLogger(RevenueIngestService::class.java)
    }
}
