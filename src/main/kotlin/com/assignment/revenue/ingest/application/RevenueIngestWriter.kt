package com.assignment.revenue.ingest.application

import com.assignment.revenue.ingest.domain.IngestResult
import com.assignment.revenue.ingest.domain.RecordKey
import com.assignment.revenue.ingest.domain.RecordStatus
import com.assignment.revenue.ingest.domain.RevenueRecord
import com.assignment.revenue.ingest.persistence.NotificationRow
import com.assignment.revenue.ingest.persistence.RevenueIngestRepository
import com.assignment.revenue.notification.application.FirstSaleNotificationPayloadFactory
import com.assignment.revenue.notification.application.FirstSaleNotificationsEnqueuedEvent
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.resilience.annotation.ConcurrencyLimit
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.json.JsonMapper
import java.time.Clock
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * 검증을 통과한 레코드를 트랜잭션 하나로 저장한다(docs/DESIGN_DECISIONS.md D-05, docs/ERD.md 5절).
 *
 * - 승인은 revenue, 취소는 revenue_claim에 넣고, 이미 저장된 행은 갱신하지 않는다.
 * - 테이블 순서(revenue → revenue_claim → first_sale_notification)와 유일 키 순서를 고정해 데드락을 막는다.
 * - 호출하는 쪽에 트랜잭션이 없으면 호출할 때마다 새 트랜잭션에서 실행되므로, 잠금 충돌이 나면 다시 부를 수 있다.
 *   모든 쓰기가 ON CONFLICT라 다시 불러도 결과가 같다.
 */
@Component
class RevenueIngestWriter(
    private val revenueIngestRepository: RevenueIngestRepository,
    private val firstSaleNotificationPayloadFactory: FirstSaleNotificationPayloadFactory,
    private val jsonMapper: JsonMapper,
    private val clock: Clock,
    private val applicationEventPublisher: ApplicationEventPublisher,
) {

    /**
     * 동시에 실행하는 적재 트랜잭션 수를 DB 연결 풀보다 작게 제한해, 알림 출력 같은 배경 작업이 쓸 연결을 남긴다.
     * 한도를 넘으면 기다린다. 제한은 트랜잭션 바깥에서 걸리므로 기다리는 동안 DB 연결을 쥐지 않는다(RevenueIngestWriterTest).
     */
    @ConcurrencyLimit(limitString = "\${revenue.ingest.max-concurrent-writes}")
    @Transactional
    fun store(records: List<RevenueRecord>, receivedAt: OffsetDateTime): StoreResult {
        val outcomes = mutableListOf<RecordOutcome>()
        val (approvals, cancellations) = records.partition { it.status == RecordStatus.APPROVED }
        val approvalCandidates = firstOccurrences(approvals, outcomes)
        val cancellationCandidates = firstOccurrences(cancellations, outcomes)

        val inserted = revenueIngestRepository.insertApprovals(approvalCandidates.sortedBy { it.key }, receivedAt)
        val approvalIds = inserted.associate { it.key to it.id }
        classify(
            "revenue",
            approvalCandidates,
            approvalIds.keys,
            revenueIngestRepository::findStoredApprovals,
            outcomes,
        )

        val insertedClaims =
            revenueIngestRepository.insertCancellations(cancellationCandidates.sortedBy { it.key }, receivedAt)
        classify(
            "revenue_claim",
            cancellationCandidates,
            insertedClaims,
            revenueIngestRepository::findStoredCancellations,
            outcomes,
        )

        val created = approvalCandidates.filter { it.key in approvalIds }
        val notificationIds = createNotifications(created, approvalIds)
        if (notificationIds.isNotEmpty()) {
            // 리스너는 커밋된 뒤에만 받으므로, 롤백되거나 재시도로 버려진 시도의 알림은 출력되지 않는다.
            applicationEventPublisher.publishEvent(FirstSaleNotificationsEnqueuedEvent(notificationIds))
        }
        return StoreResult(outcomes, notificationIds.size)
    }

    /** 같은 요청 안에서 키가 겹치면 배열 순서상 첫 레코드만 저장 후보로 남긴다. */
    private fun firstOccurrences(records: List<RevenueRecord>, outcomes: MutableList<RecordOutcome>): List<RevenueRecord> {
        val firsts = LinkedHashMap<RecordKey, RevenueRecord>()
        for (record in records) {
            val first = firsts.putIfAbsent(record.key, record) ?: continue
            outcomes += if (first.payload == record.payload) {
                record.outcome(IngestResult.DUPLICATE, "같은 요청에 같은 레코드가 이미 있습니다.")
            } else {
                record.outcome(IngestResult.CONFLICT, "같은 요청에 같은 키로 내용이 다른 레코드가 이미 있습니다.")
            }
        }
        return firsts.values.toList()
    }

    private fun classify(
        table: String,
        candidates: List<RevenueRecord>,
        insertedKeys: Set<RecordKey>,
        findStored: (List<RevenueRecord>) -> Map<RecordKey, Boolean>,
        outcomes: MutableList<RecordOutcome>,
    ) {
        val (created, existing) = candidates.partition { it.key in insertedKeys }
        created.forEach { outcomes += it.outcome(IngestResult.CREATED) }
        val sameAsStored = findStored(existing)
        for (record in existing) {
            if (checkNotNull(sameAsStored[record.key]) { "Stored row not found for ${record.key}" }) {
                outcomes += record.outcome(IngestResult.DUPLICATE, "이미 저장된 레코드입니다.")
            } else {
                // 같은 키, 같은 종류인데 내용이 다른 재전송은 저장하지 않고 드러내기만 한다(docs/ERD.md E-8).
                log.warn("Ignored conflicting record: table={}, source={}, sourceTxnId={}", table, record.source, record.sourceTxnId)
                outcomes += record.outcome(IngestResult.CONFLICT, "같은 키로 내용이 다른 레코드가 이미 저장되어 있습니다.")
            }
        }
    }

    /**
     * 새로 저장된 승인 가운데 첫 매출 알림 조건을 만족하는 레코드를 모두 알림 대기 행 후보로 넘긴다.
     * 같은 키의 클레임이 있는 후보를 거른 뒤 사업장·영업일마다 배열 순서상 첫 건을 고르는 일은
     * 리포지토리 SQL이 한다(docs/SPEC_DECISIONS.md S-03, S-12).
     */
    private fun createNotifications(created: List<RevenueRecord>, approvalIds: Map<RecordKey, Long>): List<Long> {
        val today = LocalDate.now(clock)
        val candidates = created.filter { it.amount > 0 && it.businessDate == today && it.detail.firstSaleEligible }
        if (candidates.isEmpty()) return emptyList()
        val payloads = firstSaleNotificationPayloadFactory.create(candidates)
        val rows = candidates.map {
            NotificationRow(
                businessId = it.businessId,
                businessDate = it.businessDate,
                revenueId = approvalIds.getValue(it.key),
                key = it.key,
                requestIndex = it.index,
                payloadJson = jsonMapper.writeValueAsString(payloads.getValue(it)),
            )
        }
        return revenueIngestRepository.insertNotifications(rows)
    }

    private fun RevenueRecord.outcome(result: IngestResult, reason: String? = null) =
        RecordOutcome(index, source, sourceTxnId, revenueType, result, reason)

    companion object {
        private val log = LoggerFactory.getLogger(RevenueIngestWriter::class.java)
    }
}
