package com.assignment.revenue.notification.persistence

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime

@Repository
class FirstSaleNotificationRepository(
    private val jdbcTemplate: JdbcTemplate,
) {

    /** 아직 출력하지 않은 행의 id를 오래된 순으로 돌려준다. 잠그지 않으므로 출력하기 직전에 lockPending으로 다시 잡는다. */
    fun findPendingIds(limit: Int): List<Long> =
        jdbcTemplate.queryForList(
            "SELECT id FROM first_sale_notification WHERE printed_at IS NULL ORDER BY id LIMIT ?",
            Long::class.java,
            limit,
        ).filterNotNull()

    /** 아직 출력하지 않은 행을 잠근다. 다른 트랜잭션이 잡고 있거나 이미 출력했으면 null이다. */
    fun lockPending(id: Long): PendingFirstSaleNotification? =
        jdbcTemplate.query(
            """
            SELECT id, payload::text AS payload FROM first_sale_notification
            WHERE id = ? AND printed_at IS NULL
            FOR UPDATE SKIP LOCKED
            """.trimIndent(),
            { rs, _ -> PendingFirstSaleNotification(rs.getLong("id"), rs.getString("payload")) },
            id,
        ).firstOrNull()

    /**
     * 출력 시각을 DB 시계(clock_timestamp())로 기록하고, 지연 계산과 지표에 쓸 매출 행의 저장·수신 시각과 revenue_type을 함께 돌려준다.
     * 매출 행은 조인하지 않고 id로 하나씩 찾는다. 통계가 비어 있을 때 조인이 순차 스캔으로 풀리는 것을 피하려는 것이다(docs/10 5.1절).
     */
    fun markPrinted(id: Long): PrintedFirstSaleNotification =
        checkNotNull(
            jdbcTemplate.queryForObject(
                """
                UPDATE first_sale_notification n SET printed_at = clock_timestamp()
                WHERE n.id = ?
                RETURNING n.printed_at,
                          (SELECT r.created_at FROM revenue r WHERE r.id = n.revenue_id) AS created_at,
                          (SELECT r.received_at FROM revenue r WHERE r.id = n.revenue_id) AS received_at,
                          (SELECT r.revenue_type FROM revenue r WHERE r.id = n.revenue_id) AS revenue_type
                """.trimIndent(),
                { rs, _ ->
                    PrintedFirstSaleNotification(
                        printedAt = rs.getObject("printed_at", OffsetDateTime::class.java),
                        revenueCreatedAt = rs.getObject("created_at", OffsetDateTime::class.java),
                        revenueReceivedAt = rs.getObject("received_at", OffsetDateTime::class.java),
                        revenueType = rs.getString("revenue_type"),
                    )
                },
                id,
            ),
        )
}
