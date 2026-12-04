package com.assignment.revenue.ingest.persistence

import com.assignment.revenue.record.domain.RecordKey
import com.assignment.revenue.record.domain.RevenueRecord
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import tools.jackson.databind.json.JsonMapper
import java.time.OffsetDateTime

/**
 * 적재 경로의 쓰기와 비교 조회(docs/ERD.md 5절).
 * 모든 쓰기는 INSERT … ON CONFLICT DO NOTHING이고, 이미 저장된 행은 잠그지 않는다.
 * 호출하는 쪽은 데드락을 막으려고 행을 유일 키 순서로 정렬해 넘긴다.
 */
@Repository
class RevenueIngestRepository(
    private val jdbcTemplate: JdbcTemplate,
    private val jsonMapper: JsonMapper,
) {

    /** 새로 들어간 승인의 키와 id를 돌려준다. 이미 있던 키는 담지 않는다. */
    fun insertApprovals(records: List<RevenueRecord>, receivedAt: OffsetDateTime): Map<RecordKey, Long> {
        if (records.isEmpty()) return emptyMap()
        val sql = """
            INSERT INTO revenue (business_id, revenue_type, source, source_txn_id, amount,
                                 transacted_at, business_date, raw_payload, received_at)
            VALUES ${placeholders(records.size, "(?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)")}
            ON CONFLICT (source, source_txn_id) DO NOTHING
            RETURNING id, source, source_txn_id
        """.trimIndent()
        val args = records.flatMap { recordColumns(it) + receivedAt }
        return jdbcTemplate.query(sql, { rs, _ ->
            RecordKey(rs.getString("source"), rs.getString("source_txn_id")) to rs.getLong("id")
        }, *args.toTypedArray()).toMap()
    }

    fun insertCancellations(records: List<RevenueRecord>, receivedAt: OffsetDateTime): Set<RecordKey> {
        if (records.isEmpty()) return emptySet()
        val sql = """
            INSERT INTO revenue_claim (claim_type, business_id, revenue_type, source, source_txn_id, amount,
                                       transacted_at, business_date, raw_payload, received_at)
            VALUES ${placeholders(records.size, "('CANCEL', ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)")}
            ON CONFLICT (source, source_txn_id, claim_type) DO NOTHING
            RETURNING source, source_txn_id
        """.trimIndent()
        val args = records.flatMap { recordColumns(it) + receivedAt }
        return jdbcTemplate.query(sql, { rs, _ ->
            RecordKey(rs.getString("source"), rs.getString("source_txn_id"))
        }, *args.toTypedArray()).toSet()
    }

    /** 이미 저장된 승인과 들어온 원문이 같은지(jsonb 동등 비교)를 키별로 돌려준다. */
    fun findStoredApprovals(records: List<RevenueRecord>): Map<RecordKey, Boolean> =
        findStored("revenue", "", records)

    /** 이미 저장된 취소와 들어온 원문이 같은지(jsonb 동등 비교)를 키별로 돌려준다. */
    fun findStoredCancellations(records: List<RevenueRecord>): Map<RecordKey, Boolean> =
        findStored("revenue_claim", "AND t.claim_type = 'CANCEL'", records)

    /**
     * 알림 대기 행을 넣는다. 같은 키의 클레임이 있는 승인을 먼저 거르고(docs/SPEC_DECISIONS.md S-12), 남은 후보 가운데
     * 사업장·영업일마다 요청 배열 순서상 첫 건 하나만 넣는다(docs/SPEC_DECISIONS.md S-03). 이미 행이 있는 사업장·영업일은 건너뛴다.
     * 클레임을 보기 전에 후보를 줄이면 클레임이 있는 승인이 자리를 차지해 다른 승인으로 알리지 못하므로, 고르는 일을 이 SQL에서 한다.
     * (business_id, business_date) 순서로 넣어 잠금 순서를 고정한다. 새로 넣은 행의 id를 돌려준다.
     * 클레임 확인에 쓰는 키는 VALUES로 직접 받는다. revenue와 조인하면 통계가 빈 테이블에서 만든 실행 계획이
     * revenue를 순차 스캔하는 채로 남을 수 있기 때문이다(docs/LOAD_TEST.md 5.1절).
     */
    fun insertNotifications(rows: List<NotificationRow>): List<Long> {
        if (rows.isEmpty()) return emptyList()
        val sql = """
            INSERT INTO first_sale_notification (business_id, business_date, revenue_id, payload)
            SELECT DISTINCT ON (v.business_id, v.business_date) v.business_id, v.business_date, v.revenue_id, v.payload
            FROM (VALUES ${placeholders(rows.size, "(?::bigint, ?::date, ?::bigint, ?::int, ?::varchar, ?::varchar, ?::jsonb)")})
                AS v (business_id, business_date, revenue_id, request_index, source, source_txn_id, payload)
            WHERE NOT EXISTS (
                SELECT 1 FROM revenue_claim c WHERE c.source = v.source AND c.source_txn_id = v.source_txn_id
            )
            ORDER BY v.business_id, v.business_date, v.request_index
            ON CONFLICT (business_id, business_date) DO NOTHING
            RETURNING id
        """.trimIndent()
        val args = rows.flatMap {
            listOf<Any>(it.businessId, it.businessDate, it.revenueId, it.requestIndex, it.key.source, it.key.sourceTxnId, it.payloadJson)
        }
        return jdbcTemplate.queryForList(sql, Long::class.java, *args.toTypedArray()).filterNotNull()
    }

    private fun findStored(table: String, extraCondition: String, records: List<RevenueRecord>): Map<RecordKey, Boolean> {
        if (records.isEmpty()) return emptyMap()
        val sql = """
            SELECT t.source, t.source_txn_id, (t.raw_payload = v.payload) AS same
            FROM $table t
            JOIN (VALUES ${placeholders(records.size, "(?, ?, ?::jsonb)")}) AS v (source, source_txn_id, payload)
              ON t.source = v.source AND t.source_txn_id = v.source_txn_id $extraCondition
        """.trimIndent()
        val args = records.flatMap { listOf(it.source, it.sourceTxnId, payloadJson(it)) }
        return jdbcTemplate.query(sql, { rs, _ ->
            RecordKey(rs.getString("source"), rs.getString("source_txn_id")) to rs.getBoolean("same")
        }, *args.toTypedArray()).toMap()
    }

    private fun recordColumns(record: RevenueRecord): List<Any> = listOf(
        record.businessId,
        record.revenueType.name,
        record.source,
        record.sourceTxnId,
        record.amount,
        record.transactedAt,
        record.businessDate,
        payloadJson(record),
    )

    private fun payloadJson(record: RevenueRecord): String = jsonMapper.writeValueAsString(record.payload)

    private fun placeholders(count: Int, row: String): String = List(count) { row }.joinToString(", ")
}
