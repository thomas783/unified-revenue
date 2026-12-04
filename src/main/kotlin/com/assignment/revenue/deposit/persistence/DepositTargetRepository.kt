package com.assignment.revenue.deposit.persistence

import com.assignment.revenue.deposit.domain.DepositDateResult
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Date

/**
 * 입금예정일 보강 대상 행을 다룬다(docs/09-erd.md 5절). 여러 인스턴스가 함께 돌아도 FOR UPDATE SKIP LOCKED로 행을 나눠 가져간다.
 * 갱신은 행마다 기본키로 한다. VALUES와 조인하면 통계가 비어 있을 때 순차 스캔으로 풀릴 수 있기 때문이다(docs/10 5.1절).
 */
@Repository
class DepositTargetRepository(
    private val jdbcTemplate: JdbcTemplate,
) {

    /** PENDING 행을 오래된 순으로 잠근다. 다른 트랜잭션이 잡은 행은 건너뛴다. */
    fun lockPending(table: DepositTable, limit: Int): List<DepositTarget> =
        jdbcTemplate.query(
            """
            SELECT id, business_date FROM ${table.tableName}
            WHERE deposit_status = 'PENDING'
            ORDER BY id
            LIMIT ?
            FOR UPDATE SKIP LOCKED
            """.trimIndent(),
            { rs, _ -> DepositTarget(rs.getLong("id"), rs.getDate("business_date").toLocalDate()) },
            limit,
        )

    /** 계산 결과를 기록한다. 계산한 행은 DONE과 입금예정일, 달력이 없는 행은 WAITING_CALENDAR와 기다리는 연도다. */
    fun markCalculated(table: DepositTable, results: Map<Long, DepositDateResult>) {
        val calculated = results.entries.filter { it.value is DepositDateResult.Calculated }.sortedBy { it.key }
        val waiting = results.entries.filter { it.value is DepositDateResult.WaitingCalendar }.sortedBy { it.key }
        if (calculated.isNotEmpty()) {
            jdbcTemplate.batchUpdate(
                """
                UPDATE ${table.tableName}
                SET deposit_status = 'DONE', deposit_date = ?, deposit_waiting_year = NULL,
                    deposit_calculated_at = clock_timestamp(), deposit_attempts = deposit_attempts + 1
                WHERE id = ?
                """.trimIndent(),
                calculated.map { arrayOf<Any>(Date.valueOf((it.value as DepositDateResult.Calculated).depositDate), it.key) },
            )
        }
        if (waiting.isNotEmpty()) {
            jdbcTemplate.batchUpdate(
                """
                UPDATE ${table.tableName}
                SET deposit_status = 'WAITING_CALENDAR', deposit_waiting_year = ?, deposit_attempts = deposit_attempts + 1
                WHERE id = ?
                """.trimIndent(),
                waiting.map { arrayOf<Any>((it.value as DepositDateResult.WaitingCalendar).year, it.key) },
            )
        }
    }

    /** 공휴일이 적재된 연도를 기다리던 행을 PENDING으로 되돌린다. 되돌린 행 수를 돌려준다. */
    fun requeueWaiting(table: DepositTable, loadedYears: Set<Int>, limit: Int): Int {
        if (loadedYears.isEmpty()) return 0
        return jdbcTemplate.update(
            """
            UPDATE ${table.tableName} SET deposit_status = 'PENDING', deposit_waiting_year = NULL
            WHERE id IN (
                SELECT id FROM ${table.tableName}
                WHERE deposit_status = 'WAITING_CALENDAR' AND deposit_waiting_year = ANY(?)
                ORDER BY id
                LIMIT ?
                FOR UPDATE SKIP LOCKED
            )
            """.trimIndent(),
        ) { ps ->
            ps.setArray(1, ps.connection.createArrayOf("integer", loadedYears.toTypedArray()))
            ps.setInt(2, limit)
        }
    }
}
