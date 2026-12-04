package com.assignment.revenue.revenue.application.deposit

import com.assignment.revenue.support.TestcontainersConfiguration
import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Duration

// DepositDateEnricherTest와 설정이 같아 스프링 컨텍스트와 테스트용 PostgreSQL을 함께 쓴다. 묶음 크기는 50, 한 주기의 상한은 100묶음이다.
@SpringBootTest(properties = ["deposit.enrichment.batch-size=50"])
@Import(TestcontainersConfiguration::class)
@ApplyExtension(SpringExtension::class)
class DepositDateSchedulerTest(
    private val depositDateScheduler: DepositDateScheduler,
    private val depositDateEnricher: DepositDateEnricher,
    private val jdbcTemplate: JdbcTemplate,
) : BehaviorSpec({

    fun reset() {
        jdbcTemplate.execute("TRUNCATE first_sale_notification, revenue")
    }

    fun insertPending(count: Int) {
        jdbcTemplate.update(
            """
            INSERT INTO revenue (business_id, revenue_type, source, source_txn_id, status, amount,
                                 transacted_at, business_date, raw_payload, received_at)
            SELECT 1001, 'CARD', 'SHINHAN', 'S' || g, 'APPROVED', 15000,
                   '2026-11-27T10:00:00+09:00', '2026-11-27', '{}'::jsonb, clock_timestamp()
            FROM generate_series(1, ?) AS g
            """.trimIndent(),
            count,
        )
    }

    fun countByDepositStatus(): Map<String, Long> =
        jdbcTemplate.queryForList("SELECT deposit_status, count(*) AS rows FROM revenue GROUP BY deposit_status")
            .associate { (it["deposit_status"] as String) to (it["rows"] as Long) }

    // revenue 행 UPDATE가 처음 succeed번까지만 성공하고 그 뒤로는 실패하게 한다. 시퀀스는 롤백되어도 되돌아가지 않는다.
    fun <T> withUpdatesFailingAfter(succeed: Int, block: () -> T): T {
        jdbcTemplate.execute("CREATE SEQUENCE test_update_count")
        jdbcTemplate.execute(
            """
            CREATE OR REPLACE FUNCTION test_fail_update() RETURNS trigger AS $$
            BEGIN
                IF nextval('test_update_count') > $succeed THEN
                    RAISE EXCEPTION 'injected update failure';
                END IF;
                RETURN NEW;
            END
            $$ LANGUAGE plpgsql
            """.trimIndent(),
        )
        jdbcTemplate.execute("CREATE TRIGGER test_fail_update BEFORE UPDATE ON revenue FOR EACH ROW EXECUTE FUNCTION test_fail_update()")
        return try {
            block()
        } finally {
            jdbcTemplate.execute("DROP TRIGGER IF EXISTS test_fail_update ON revenue")
            jdbcTemplate.execute("DROP FUNCTION IF EXISTS test_fail_update()")
            jdbcTemplate.execute("DROP SEQUENCE IF EXISTS test_update_count")
        }
    }

    given("입금예정일을 기다리는 행이 있을 때") {

        `when`("묶음 크기보다 많은 행이 있으면") {
            reset()
            insertPending(120)
            depositDateScheduler.enrichPending()

            then("한 주기 안에서 묶음을 이어 처리해 모두 채운다") {
                countByDepositStatus() shouldBe mapOf("DONE" to 120L)
            }
        }

        `when`("한 주기의 상한(100묶음, 5,000행)보다 많은 행이 있으면") {
            reset()
            insertPending(5_001)
            depositDateScheduler.enrichPending()

            then("상한까지만 처리하고 나머지는 다음 주기로 남긴다") {
                countByDepositStatus() shouldBe mapOf("DONE" to 5_000L, "PENDING" to 1L)
            }
        }

        `when`("두 번째 묶음을 저장하다 실패하면") {
            reset()
            insertPending(120)
            val firstCycle = withUpdatesFailingAfter(succeed = 50) { runCatching { depositDateScheduler.enrichPending() } }
            val afterFailure = countByDepositStatus()
            depositDateScheduler.enrichPending()
            val afterNextCycle = countByDepositStatus()

            then("예외를 밖으로 던지지 않고, 먼저 커밋한 묶음은 남기고 나머지는 PENDING으로 둔다") {
                firstCycle.isSuccess shouldBe true
                afterFailure shouldBe mapOf("DONE" to 50L, "PENDING" to 70L)
            }

            then("다음 주기에 남은 행을 처리한다") {
                afterNextCycle shouldBe mapOf("DONE" to 120L)
            }
        }

        `when`("기다리는 행이 없으면") {
            reset()
            val result = runCatching { depositDateScheduler.enrichPending() }

            then("아무것도 하지 않고 정상으로 끝난다") {
                result.isSuccess shouldBe true
                countByDepositStatus() shouldBe emptyMap()
            }
        }

        `when`("이 스케줄러만 꺼져 있으면") {
            reset()
            insertPending(3)
            DepositDateScheduler(depositDateEnricher, DepositEnrichmentProperties(enabled = false, batchSize = 50, simulatedDelay = Duration.ZERO))
                .enrichPending()

            then("아무 행도 처리하지 않는다") {
                countByDepositStatus() shouldBe mapOf("PENDING" to 3L)
            }
        }
    }
})
