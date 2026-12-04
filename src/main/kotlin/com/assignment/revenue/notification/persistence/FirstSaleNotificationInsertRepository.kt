package com.assignment.revenue.notification.persistence

import com.assignment.revenue.notification.persistence.dto.NotificationRow
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.queryForList
import org.springframework.stereotype.Repository

/**
 * 알림 대기 행을 넣는 SQL(docs/ERD.md 5절). 고르기와 넣기를 한 문장으로 하므로 JPA 대신 SQL로 쓴다.
 * 행을 잠그고 출력 시각을 남기는 일은 FirstSaleNotificationRepository(JPA)가 한다.
 */
@Repository
class FirstSaleNotificationInsertRepository(
    private val jdbcTemplate: JdbcTemplate,
) {

    /**
     * 알림 대기 행을 넣는다. 같은 키의 취소 행이 있는 승인을 먼저 거르고(docs/SPEC_DECISIONS.md S-12), 남은 후보 가운데
     * 사업장·영업일마다 요청 배열 순서상 첫 건 하나만 넣는다(docs/SPEC_DECISIONS.md S-03). 이미 행이 있는 사업장·영업일은 건너뛴다.
     * 취소를 보기 전에 후보를 줄이면 취소된 승인이 자리를 차지해 다른 승인으로 알리지 못하므로, 고르는 일을 이 SQL에서 한다.
     * (business_id, business_date) 순서로 넣어 잠금 순서를 고정한다. 새로 넣은 행의 id를 돌려준다.
     * 취소 확인에 쓰는 키는 승인 행과 조인하지 않고 VALUES로 직접 받는다. revenue와 조인하면 통계가 빈 테이블에서 만든 실행 계획이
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
                SELECT 1 FROM revenue c WHERE c.source = v.source AND c.source_txn_id = v.source_txn_id AND c.status = 'CANCELED'
            )
            ORDER BY v.business_id, v.business_date, v.request_index
            ON CONFLICT (business_id, business_date) DO NOTHING
            RETURNING id
        """.trimIndent()
        val args = rows.flatMap {
            listOf<Any>(it.businessId, it.businessDate, it.revenueId, it.requestIndex, it.key.source, it.key.sourceTxnId, it.payloadJson)
        }
        return jdbcTemplate.queryForList<Long>(sql, *args.toTypedArray()).filterNotNull()
    }

    private fun placeholders(count: Int, row: String): String = List(count) { row }.joinToString(", ")
}
