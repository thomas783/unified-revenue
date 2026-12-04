package com.assignment.revenue.revenue.application.deposit

import com.assignment.revenue.support.TestcontainersConfiguration
import com.assignment.revenue.support.runConcurrently
import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.queryForObject

// 묶음을 작게 두어, 여러 스레드가 행을 나눠 가져가는 상황을 만든다.
@SpringBootTest(properties = ["deposit.enrichment.batch-size=50"])
@Import(TestcontainersConfiguration::class)
@ApplyExtension(SpringExtension::class)
class DepositDateEnricherTest(
    private val depositDateEnricher: DepositDateEnricher,
    private val jdbcTemplate: JdbcTemplate,
    private val meterRegistry: MeterRegistry,
) : BehaviorSpec({

    fun reset() {
        jdbcTemplate.execute("TRUNCATE first_sale_notification, revenue")
    }

    fun insert(sourceTxnId: String, businessDate: String, status: String = "APPROVED"): Long =
        checkNotNull(
            jdbcTemplate.queryForObject<Long>(
                """
                INSERT INTO revenue (business_id, revenue_type, source, source_txn_id, status, amount,
                                     transacted_at, business_date, raw_payload, received_at)
                VALUES (1001, 'CARD', 'SHINHAN', ?, ?, 15000, ?::timestamptz, ?::date, '{}'::jsonb, clock_timestamp())
                RETURNING id
                """.trimIndent(),
                sourceTxnId,
                status,
                "${businessDate}T10:00:00+09:00",
                businessDate,
            ),
        )

    fun deposit(id: Long): Map<String, Any?> = jdbcTemplate.queryForMap(
        """
        SELECT deposit_status, deposit_date::text AS deposit_date, deposit_calculated_at IS NOT NULL AS calculated
        FROM revenue WHERE id = ?
        """.trimIndent(),
        id,
    )

    fun calculated(status: String): Double =
        meterRegistry.find("deposit.dates.calculated").tag("status", status).counter()?.count() ?: 0.0

    given("입금예정일이 비어 있는 매출과 취소가 있을 때") {

        `when`("승인 3건과 취소 1건을 보강하면") {
            reset()
            val approvedBefore = calculated("APPROVED")
            val canceledBefore = calculated("CANCELED")
            repeat(3) { insert("M$it", "2026-11-27") }
            insert("M0", "2026-11-27", status = "CANCELED")
            val processed = depositDateEnricher.enrichBatch(afterId = 0)

            then("처리한 행의 id를 돌려주고, 지표는 행의 상태(승인, 취소)별로 센다") {
                processed shouldHaveSize 4
                calculated("APPROVED") - approvedBefore shouldBe 3.0
                calculated("CANCELED") - canceledBefore shouldBe 1.0
            }
        }

        `when`("보강할 행이 없으면") {
            reset()

            then("아무것도 하지 않고 빈 목록을 돌려준다") {
                depositDateEnricher.enrichBatch(afterId = 0).shouldBeEmpty()
            }
        }

        `when`("앞 묶음의 마지막 id를 넘기면") {
            reset()
            val first = insert("K1", "2026-11-27")
            val second = insert("K2", "2026-11-27")
            val processed = depositDateEnricher.enrichBatch(afterId = first)

            then("그보다 큰 id의 행만 처리하고, 앞의 행은 다음 주기가 처음부터 읽을 때 처리하도록 남긴다") {
                processed shouldBe listOf(second)
                deposit(first)["deposit_status"] shouldBe "PENDING"
            }
        }

        `when`("보강을 한 묶음 돌리면") {
            reset()
            val friday = insert("D1", "2026-11-27")
            val christmasEve = insert("D2", "2026-12-24")
            val yearEnd = insert("D3", "2026-12-30")
            val needs2028 = insert("D4", "2027-12-30")
            val cancel = insert("D1", "2026-11-27", status = "CANCELED")
            depositDateEnricher.enrichBatch(afterId = 0)

            then("business_date 다음 날부터 주말과 공휴일을 빼고 두 번째 영업일을 채운다") {
                deposit(friday) shouldBe
                    mapOf("deposit_status" to "DONE", "deposit_date" to "2026-12-01", "calculated" to true)
                deposit(christmasEve)["deposit_date"] shouldBe "2026-12-29"
                deposit(yearEnd)["deposit_date"] shouldBe "2027-01-04"
            }

            then("취소도 같은 규칙으로 차감 예정일을 채운다") {
                deposit(cancel)["deposit_date"] shouldBe "2026-12-01"
            }

            then("공휴일이 적재되지 않은 연도도 기다리지 않고 주말만 빼고 채운다") {
                deposit(needs2028)["deposit_date"] shouldBe "2028-01-03"
            }
        }

        `when`("여러 스레드가 동시에 보강하면") {
            reset()
            repeat(300) { insert("C$it", "2026-11-27") }
            // 스레드마다 처리할 행이 없을 때까지(최대 100묶음) 묶음을 돌리고, 처리한 행 수를 더한다.
            val processed = runConcurrently(threads = 4) {
                generateSequence { depositDateEnricher.enrichBatch(afterId = 0).size.takeIf { it > 0 } }.take(100).sum()
            }.sum()
            val done = jdbcTemplate.queryForObject<Long>("SELECT count(*) FROM revenue WHERE deposit_status = 'DONE'")

            then("행을 나눠 가져가 모든 행을 한 번씩만 계산한다") {
                // 같은 행을 두 스레드가 처리하면 처리한 행 수의 합이 300을 넘는다.
                processed shouldBe 300
                done shouldBe 300L
            }
        }
    }
})
