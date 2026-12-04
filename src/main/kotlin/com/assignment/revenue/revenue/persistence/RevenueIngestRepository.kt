package com.assignment.revenue.revenue.persistence

import com.assignment.revenue.revenue.domain.RecordKey
import com.assignment.revenue.revenue.domain.RecordStatus
import com.assignment.revenue.revenue.domain.RevenueRecord
import com.assignment.revenue.revenue.domain.RevenueRowKey
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import tools.jackson.databind.json.JsonMapper
import java.sql.ResultSet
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

    /**
     * 승인과 취소를 한 문장으로 넣고, 새로 들어간 행의 키와 id를 돌려준다. 이미 있던 (source, source_txn_id, status)는 담지 않는다.
     * 호출하는 쪽은 데드락을 막으려고 행을 RevenueRowKey 순서로 정렬해 넘긴다.
     */
    fun insertRecords(records: List<RevenueRecord>, receivedAt: OffsetDateTime): Map<RevenueRowKey, Long> {
        if (records.isEmpty()) return emptyMap()
        val sql = """
            INSERT INTO revenue (business_id, revenue_type, source, source_txn_id, status, amount,
                                 transacted_at, business_date, raw_payload, received_at)
            VALUES ${placeholders(records.size, "(?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)")}
            ON CONFLICT (source, source_txn_id, status) DO NOTHING
            RETURNING id, source, source_txn_id, status
        """.trimIndent()
        val args = records.flatMap { recordColumns(it) + receivedAt }
        return jdbcTemplate.query(sql, { rs, _ -> rowKey(rs) to rs.getLong("id") }, *args.toTypedArray()).toMap()
    }

    /** 이미 저장된 행과 들어온 원문이 같은지(jsonb 동등 비교)를 행 키별로 돌려준다. */
    fun findStoredRecords(records: List<RevenueRecord>): Map<RevenueRowKey, Boolean> {
        if (records.isEmpty()) return emptyMap()
        val sql = """
            SELECT t.source, t.source_txn_id, t.status, (t.raw_payload = v.payload) AS same
            FROM revenue t
            JOIN (VALUES ${placeholders(records.size, "(?, ?, ?, ?::jsonb)")}) AS v (source, source_txn_id, status, payload)
              ON t.source = v.source AND t.source_txn_id = v.source_txn_id AND t.status = v.status
        """.trimIndent()
        val args = records.flatMap { listOf(it.source, it.sourceTxnId, it.status.name, payloadJson(it)) }
        return jdbcTemplate.query(sql, { rs, _ -> rowKey(rs) to rs.getBoolean("same") }, *args.toTypedArray()).toMap()
    }

    private fun rowKey(rs: ResultSet): RevenueRowKey = RevenueRowKey(
        RecordKey(rs.getString("source"), rs.getString("source_txn_id")),
        RecordStatus.valueOf(rs.getString("status")),
    )

    private fun recordColumns(record: RevenueRecord): List<Any> = listOf(
        record.businessId,
        record.revenueType.name,
        record.source,
        record.sourceTxnId,
        record.status.name,
        record.amount,
        record.transactedAt,
        record.businessDate,
        payloadJson(record),
    )

    private fun payloadJson(record: RevenueRecord): String = jsonMapper.writeValueAsString(record.payload)

    private fun placeholders(count: Int, row: String): String = List(count) { row }.joinToString(", ")
}
