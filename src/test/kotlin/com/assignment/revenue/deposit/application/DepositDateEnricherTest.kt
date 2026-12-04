package com.assignment.revenue.deposit.application

import com.assignment.revenue.deposit.persistence.DepositTable
import com.assignment.revenue.support.TestcontainersConfiguration
import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

// 묶음을 작게 두어, 여러 스레드가 행을 나눠 가져가는 상황을 만든다.
@SpringBootTest(properties = ["deposit.enrichment.batch-size=50"])
@Import(TestcontainersConfiguration::class)
@ApplyExtension(SpringExtension::class)
class DepositDateEnricherTest(
    private val depositDateEnricher: DepositDateEnricher,
    private val jdbcTemplate: JdbcTemplate,
) : BehaviorSpec({

    fun reset() {
        jdbcTemplate.execute("TRUNCATE first_sale_notification, revenue, revenue_claim")
    }

    fun insert(table: DepositTable, sourceTxnId: String, businessDate: String): Long {
        val claimColumn = if (table == DepositTable.REVENUE_CLAIM) "claim_type, " else ""
        val claimValue = if (table == DepositTable.REVENUE_CLAIM) "'CANCEL', " else ""
        return checkNotNull(
            jdbcTemplate.queryForObject(
                """
                INSERT INTO ${table.tableName} (${claimColumn}business_id, revenue_type, source, source_txn_id, amount,
                                                transacted_at, business_date, raw_payload, received_at)
                VALUES (${claimValue}1001, 'CARD', 'SHINHAN', ?, 15000, ?::timestamptz, ?::date, '{}'::jsonb, clock_timestamp())
                RETURNING id
                """.trimIndent(),
                Long::class.java,
                sourceTxnId,
                "${businessDate}T10:00:00+09:00",
                businessDate,
            ),
        )
    }

    fun deposit(table: DepositTable, id: Long): Map<String, Any?> = jdbcTemplate.queryForMap(
        """
        SELECT deposit_status, deposit_date::text AS deposit_date, deposit_waiting_year, deposit_attempts,
               deposit_calculated_at IS NOT NULL AS calculated
        FROM ${table.tableName} WHERE id = ?
        """.trimIndent(),
        id,
    )

    given("입금예정일이 비어 있는 매출과 취소가 있을 때") {

        `when`("보강을 한 묶음 돌리면") {
            reset()
            val friday = insert(DepositTable.REVENUE, "D1", "2026-11-27")
            val christmasEve = insert(DepositTable.REVENUE, "D2", "2026-12-24")
            val yearEnd = insert(DepositTable.REVENUE, "D3", "2026-12-30")
            val needs2028 = insert(DepositTable.REVENUE, "D4", "2027-12-30")
            val cancel = insert(DepositTable.REVENUE_CLAIM, "D1", "2026-11-27")
            depositDateEnricher.enrichBatch(DepositTable.REVENUE)
            depositDateEnricher.enrichBatch(DepositTable.REVENUE_CLAIM)

            then("business_date 다음 날부터 주말과 공휴일을 빼고 두 번째 영업일을 채운다") {
                deposit(DepositTable.REVENUE, friday) shouldBe
                    mapOf("deposit_status" to "DONE", "deposit_date" to "2026-12-01", "deposit_waiting_year" to null, "deposit_attempts" to 1, "calculated" to true)
                deposit(DepositTable.REVENUE, christmasEve)["deposit_date"] shouldBe "2026-12-29"
                deposit(DepositTable.REVENUE, yearEnd)["deposit_date"] shouldBe "2027-01-04"
            }

            then("취소도 같은 규칙으로 차감 예정일을 채운다") {
                deposit(DepositTable.REVENUE_CLAIM, cancel)["deposit_date"] shouldBe "2026-12-01"
            }

            then("공휴일이 적재되지 않은 연도에 닿으면 WAITING_CALENDAR와 그 연도를 남긴다") {
                deposit(DepositTable.REVENUE, needs2028) shouldBe
                    mapOf("deposit_status" to "WAITING_CALENDAR", "deposit_date" to null, "deposit_waiting_year" to 2028, "deposit_attempts" to 1, "calculated" to false)
            }
        }

        `when`("기다리던 연도의 공휴일이 들어온 뒤 다시 돌리면") {
            reset()
            val needs2028 = insert(DepositTable.REVENUE, "W1", "2027-12-30")
            depositDateEnricher.enrichBatch(DepositTable.REVENUE)
            val requeued = try {
                jdbcTemplate.update("INSERT INTO holiday (holiday_date, name) VALUES ('2028-01-01', '1월 1일')")
                depositDateEnricher.requeueWaiting(DepositTable.REVENUE).also { depositDateEnricher.enrichBatch(DepositTable.REVENUE) }
            } finally {
                jdbcTemplate.update("DELETE FROM holiday WHERE holiday_date = '2028-01-01'")
            }
            val after = deposit(DepositTable.REVENUE, needs2028)

            then("대기 행을 PENDING으로 되돌려 계산한다") {
                requeued shouldBe 1
                after["deposit_status"] shouldBe "DONE"
                after["deposit_date"] shouldBe "2028-01-03"
                after["deposit_attempts"] shouldBe 2
            }
        }

        `when`("여러 스레드가 동시에 보강하면") {
            reset()
            repeat(300) { insert(DepositTable.REVENUE, "C$it", "2026-11-27") }
            val threads = 4
            val start = CountDownLatch(1)
            val executor = Executors.newFixedThreadPool(threads)
            var processed = 0
            try {
                val futures = (1..threads).map {
                    executor.submit(
                        Callable {
                            start.await()
                            var processed = 0
                            var rounds = 0
                            while (rounds++ < 100) {
                                val count = depositDateEnricher.enrichBatch(DepositTable.REVENUE)
                                if (count == 0) break
                                processed += count
                            }
                            processed
                        },
                    )
                }
                start.countDown()
                processed = futures.sumOf { it.get() }
            } finally {
                executor.shutdown()
            }
            val summary = jdbcTemplate.queryForMap(
                "SELECT count(*) FILTER (WHERE deposit_status = 'DONE') AS done, max(deposit_attempts) AS max_attempts FROM revenue",
            )

            then("행을 나눠 가져가 모든 행을 한 번씩만 계산한다") {
                // 같은 행을 두 스레드가 처리하면 처리한 행 수의 합이 300을 넘는다. 엔티티는 읽은 시도 횟수에 1을 더해 쓰므로
                // 겹쳐 처리해도 횟수가 1로 남을 수 있어, 횟수만으로는 겹친 처리를 잡지 못한다.
                processed shouldBe 300
                summary["done"] shouldBe 300L
                summary["max_attempts"] shouldBe 1
            }
        }
    }
})
