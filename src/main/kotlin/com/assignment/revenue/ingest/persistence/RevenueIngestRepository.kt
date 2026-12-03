package com.assignment.revenue.ingest.persistence

import com.assignment.revenue.ingest.domain.RecordKey
import com.assignment.revenue.ingest.domain.RevenueRecord
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import tools.jackson.databind.json.JsonMapper
import java.time.OffsetDateTime

/**
 * 적재 경로의 쓰기와 비교 조회(docs/09-erd.md 5절).
 * 모든 쓰기는 INSERT … ON CONFLICT DO NOTHING이고, 이미 저장된 행은 잠그지 않는다.
 * 호출하는 쪽은 데드락을 막으려고 행을 유일 키 순서로 정렬해 넘긴다.
 */
@Repository
class RevenueIngestRepository(
    private val jdbcTemplate: JdbcTemplate,
    private val jsonMapper: JsonMapper,
) {

    fun insertApprovals(records: List<RevenueRecord>, receivedAt: OffsetDateTime): List<InsertedApproval> {
        if (records.isEmpty()) return emptyList()
        val sql = """
            INSERT INTO revenue (business_id, revenue_type, source, source_txn_id, amount,
                                 transacted_at, business_date, raw_payload, received_at)
            VALUES ${placeholders(records.size, "(?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)")}
            ON CONFLICT (source, source_txn_id) DO NOTHING
            RETURNING id, source, source_txn_id
        """.trimIndent()
        val args = records.flatMap { recordColumns(it) + receivedAt }
        return jdbcTemplate.query(sql, { rs, _ ->
            InsertedApproval(rs.getLong("id"), RecordKey(rs.getString("source"), rs.getString("source_txn_id")))
        }, *args.toTypedArray())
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
     * 알림 대기 행을 넣는다. 같은 키의 클레임이 이미 있는 승인으로는 만들지 않는다(docs/02 S-12).
     * 넣은 행 수를 돌려준다.
     */
    fun insertNotifications(rows: List<NotificationRow>): Int {
        if (rows.isEmpty()) return 0
        val sql = """
            INSERT INTO first_sale_notification (business_id, business_date, revenue_id, payload)
            SELECT v.business_id, v.business_date, v.revenue_id, v.payload
            FROM (VALUES ${placeholders(rows.size, "(?::bigint, ?::date, ?::bigint, ?::jsonb)")})
                AS v (business_id, business_date, revenue_id, payload)
            JOIN revenue r ON r.id = v.revenue_id
            WHERE NOT EXISTS (
                SELECT 1 FROM revenue_claim c WHERE c.source = r.source AND c.source_txn_id = r.source_txn_id
            )
            ORDER BY v.business_id, v.business_date
            ON CONFLICT (business_id, business_date) DO NOTHING
        """.trimIndent()
        val args = rows.flatMap { listOf<Any>(it.businessId, it.businessDate, it.revenueId, it.payloadJson) }
        return jdbcTemplate.update(sql, *args.toTypedArray())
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
