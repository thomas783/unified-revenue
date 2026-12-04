package com.assignment.revenue.revenue.application.ingest

import com.assignment.revenue.revenue.application.ingest.dto.IngestResult
import com.assignment.revenue.revenue.application.ingest.dto.RecordOutcome
import com.assignment.revenue.revenue.application.ingest.dto.StoredApproval
import com.assignment.revenue.revenue.domain.RecordStatus
import com.assignment.revenue.revenue.domain.RevenueRecord
import com.assignment.revenue.revenue.persistence.RevenueIngestRepository
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.resilience.annotation.ConcurrencyLimit
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode
import java.time.OffsetDateTime

/**
 * 검증을 통과한 레코드를 트랜잭션 하나로 저장한다(docs/DESIGN_DECISIONS.md D-05, docs/ERD.md 5절).
 *
 * - 승인과 취소를 revenue에 상태마다 한 행으로 넣고, 이미 저장된 행은 갱신하지 않는다.
 * - 새로 저장된 승인은 ApprovalsStoredEvent로 알린다. 받는 쪽(첫 매출 알림)은 이 트랜잭션 안에서 알림 대기 행을 넣는다.
 * - 테이블 순서(revenue → first_sale_notification)와 행 키 순서를 고정해 데드락을 막는다.
 * - 호출하는 쪽에 트랜잭션이 없으면 호출할 때마다 새 트랜잭션에서 실행되므로, 잠금 충돌이 나면 다시 부를 수 있다.
 *   모든 쓰기가 ON CONFLICT라 다시 불러도 결과가 같다.
 */
@Component
class RevenueIngestWriter(
    private val revenueIngestRepository: RevenueIngestRepository,
    private val applicationEventPublisher: ApplicationEventPublisher,
) {

    /**
     * 동시에 실행하는 적재 트랜잭션 수를 DB 연결 풀보다 작게 제한해, 알림 출력 같은 배경 작업이 쓸 연결을 남긴다.
     * 한도를 넘으면 기다린다. 제한은 트랜잭션 바깥에서 걸리므로 기다리는 동안 DB 연결을 쥐지 않는다(RevenueIngestWriterTest).
     */
    @ConcurrencyLimit(limitString = "\${revenue.ingest.max-concurrent-writes}")
    @Transactional
    fun store(records: List<RevenueRecord>, receivedAt: OffsetDateTime): List<RecordOutcome> {
        val (candidates, repeated) = splitRepeatedKeys(records)
        val insertedIds = revenueIngestRepository.insertRecords(candidates.sortedBy { it.rowKey }, receivedAt)
        val (created, existing) = candidates.partition { it.rowKey in insertedIds }

        val storedApprovals = created
            .filter { it.status == RecordStatus.APPROVED }
            .map { StoredApproval(it, insertedIds.getValue(it.rowKey)) }
        if (storedApprovals.isNotEmpty()) {
            // 리스너는 이 트랜잭션 안에서 동기로 실행되므로, 리스너가 쓴 행도 매출 행과 함께 커밋되거나 롤백된다.
            applicationEventPublisher.publishEvent(ApprovalsStoredEvent(storedApprovals))
        }
        return repeated + created.map { it.outcome(IngestResult.CREATED) } + compareWithStored(existing)
    }

    /**
     * 같은 요청 안에서 행 키가 겹치면 배열 순서상 첫 레코드만 저장 후보로 남긴다.
     * 저장 후보와, 뒤에 겹친 레코드의 결과(DUPLICATE나 CONFLICT)를 돌려준다.
     */
    private fun splitRepeatedKeys(records: List<RevenueRecord>): Pair<List<RevenueRecord>, List<RecordOutcome>> {
        val groups = records.groupBy { it.rowKey }.values
        val repeated = groups.flatMap { group ->
            val first = group.first()
            group.drop(1).map { record ->
                if (record.payload.equals(SAME_AS_JSONB, first.payload)) {
                    record.outcome(IngestResult.DUPLICATE, "같은 요청에 같은 레코드가 이미 있습니다.")
                } else {
                    record.outcome(IngestResult.CONFLICT, "같은 요청에 같은 키로 내용이 다른 레코드가 이미 있습니다.")
                }
            }
        }
        return groups.map { it.first() } to repeated
    }

    /** 이미 있던 행은 저장된 원문과 비교해 DUPLICATE나 CONFLICT로 정한다. */
    private fun compareWithStored(existing: List<RevenueRecord>): List<RecordOutcome> {
        val sameAsStored = revenueIngestRepository.findStoredRecords(existing)
        return existing.map { record ->
            if (checkNotNull(sameAsStored[record.rowKey]) { "Stored row not found for ${record.rowKey}" }) {
                record.outcome(IngestResult.DUPLICATE, "이미 저장된 레코드입니다.")
            } else {
                // 같은 키, 같은 종류인데 내용이 다른 재전송은 저장하지 않고 드러내기만 한다(docs/ERD.md E-8).
                log.warn("Ignored conflicting record: source={}, sourceTxnId={}, status={}", record.source, record.sourceTxnId, record.status)
                record.outcome(IngestResult.CONFLICT, "같은 키로 내용이 다른 레코드가 이미 저장되어 있습니다.")
            }
        }
    }

    private fun RevenueRecord.outcome(result: IngestResult, reason: String? = null) =
        RecordOutcome(index, source, sourceTxnId, revenueType, result, reason)

    companion object {
        private val log = LoggerFactory.getLogger(RevenueIngestWriter::class.java)

        /**
         * 저장된 행과 비교하는 jsonb `=`와 같은 기준으로 같은 요청 안의 원문을 비교한다. jsonb는 숫자를 값으로 비교해 1, 1.0, 1.10을 같다고 보는데,
         * JsonNode의 기본 equals는 숫자 노드의 종류와 자릿수까지 본다. 기준이 다르면 같은 레코드가 같은 요청 안에서는 CONFLICT,
         * 다음 요청에서는 DUPLICATE가 되므로, 숫자만 값으로 비교하고 나머지는 기본 equals를 따른다.
         */
        private val SAME_AS_JSONB = Comparator<JsonNode> { a, b ->
            when {
                a.isNumber && b.isNumber -> a.decimalValue().compareTo(b.decimalValue())
                a == b -> 0
                else -> 1
            }
        }
    }
}
