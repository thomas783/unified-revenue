package com.assignment.revenue.notification.application

import com.assignment.revenue.common.KST
import com.assignment.revenue.revenue.application.ingest.RevenueIngestWriter
import com.assignment.revenue.support.FixedClockConfiguration
import com.assignment.revenue.support.RecordingNotificationOutput
import com.assignment.revenue.support.RecordingNotificationOutputConfiguration
import com.assignment.revenue.support.TestcontainersConfiguration
import com.assignment.revenue.support.revenueRecord
import com.assignment.revenue.support.runConcurrently
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.queryForList
import org.springframework.jdbc.core.queryForObject
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import java.time.OffsetDateTime
import kotlin.time.Duration.Companion.seconds

// 테스트에서는 주기 작업이 꺼져 있으므로(src/test/resources/config/application.yaml), 커밋 직후 출력과 주기 조회를 따로 시험한다.
@SpringBootTest
@Import(TestcontainersConfiguration::class, RecordingNotificationOutputConfiguration::class, FixedClockConfiguration::class)
@ApplyExtension(SpringExtension::class)
class FirstSaleNotificationDispatcherTest(
    private val revenueIngestWriter: RevenueIngestWriter,
    private val firstSaleNotificationDispatcher: FirstSaleNotificationDispatcher,
    private val firstSaleNotificationPrinter: FirstSaleNotificationPrinter,
    private val recordingNotificationOutput: RecordingNotificationOutput,
    private val jdbcTemplate: JdbcTemplate,
    private val meterRegistry: MeterRegistry,
    clock: Clock,
) : BehaviorSpec({

    // 알림은 영업일이 오늘인 승인에만 생긴다. 시스템 시계를 쓰면 이 값을 정한 뒤 적재하기 전에 자정이 지날 때 알림이 생기지 않으므로,
    // 애플리케이션과 같은 고정 시계에서 오늘을 정한다.
    val today = LocalDate.now(clock).toString()

    fun reset() {
        jdbcTemplate.execute("TRUNCATE first_sale_notification, revenue")
        recordingNotificationOutput.clear()
    }

    fun printedAt(businessId: Long): OffsetDateTime? = jdbcTemplate.queryForList<OffsetDateTime>(
        "SELECT printed_at FROM first_sale_notification WHERE business_id = ?",
        businessId,
    ).firstOrNull()

    // 이벤트 없이 출력 대기 행만 만든다. 커밋 직후 프로세스가 멈춰 리스너가 실행되지 못한 상황과 같다.
    fun insertPendingWithoutEvent(businessId: Long): Long {
        val revenueId = checkNotNull(
            jdbcTemplate.queryForObject<Long>(
                """
                INSERT INTO revenue (business_id, revenue_type, source, source_txn_id, status, amount,
                                     transacted_at, business_date, raw_payload, received_at)
                VALUES (?, 'CARD', 'SHINHAN', ?, 'APPROVED', 15000, ?::timestamptz, ?::date, '{}'::jsonb, clock_timestamp())
                RETURNING id
                """.trimIndent(),
                businessId,
                "P$businessId",
                "${today}T09:14:05+09:00",
                today,
            ),
        )
        return checkNotNull(
            jdbcTemplate.queryForObject<Long>(
                """
                INSERT INTO first_sale_notification (business_id, business_date, revenue_id, payload)
                VALUES (?, ?::date, ?, ?::jsonb)
                RETURNING id
                """.trimIndent(),
                businessId,
                today,
                revenueId,
                """{"business_name": "사업장 $businessId", "transacted_time": "09:14", "channel_name": "신한카드", "amount": 15000}""",
            ),
        )
    }

    // 사업장마다 하나씩, 출력 대기 행 count개를 이벤트 없이 한 번에 만든다.
    fun insertPendingRows(count: Int) {
        jdbcTemplate.update(
            """
            WITH inserted AS (
                INSERT INTO revenue (business_id, revenue_type, source, source_txn_id, status, amount,
                                     transacted_at, business_date, raw_payload, received_at)
                SELECT 100000 + g, 'CARD', 'SHINHAN', 'BULK' || g, 'APPROVED', 15000,
                       ?::timestamptz, ?::date, '{}'::jsonb, clock_timestamp()
                FROM generate_series(1, ?) AS g
                RETURNING id, business_id
            )
            INSERT INTO first_sale_notification (business_id, business_date, revenue_id, payload)
            SELECT business_id, ?::date, id,
                   '{"business_name": "대량", "transacted_time": "09:14", "channel_name": "신한카드", "amount": 15000}'::jsonb
            FROM inserted
            """.trimIndent(),
            "${today}T09:14:05+09:00",
            today,
            count,
            today,
        )
    }

    fun unprintedCount(): Long =
        checkNotNull(jdbcTemplate.queryForObject<Long>("SELECT count(*) FROM first_sale_notification WHERE printed_at IS NULL"))

    given("알림 대기 행이 생기면") {

        `when`("적재 트랜잭션이 커밋되면") {
            reset()
            fun printedCards() = meterRegistry.find("first.sale.notifications.printed").tag("revenue_type", "CARD").counter()?.count() ?: 0.0
            val printedBefore = printedCards()
            revenueIngestWriter.store(
                listOf(revenueRecord(sourceTxnId = "D1", businessId = 1001, businessDate = today, transactedAt = "${today}T09:14:05+09:00")),
                OffsetDateTime.now(KST),
            )

            then("리스너가 주기 조회를 기다리지 않고 한 번 출력하고 출력 시각을 남긴다") {
                eventually(3.seconds) {
                    recordingNotificationOutput.messages() shouldContainExactly listOf(
                        "오늘 첫 매출이 확인됐어요\n맛집식당 사장님, 09:14 신한카드에서 15,000원 매출이 발생했어요. 오늘도 힘내세요!",
                    )
                    printedAt(1001).shouldNotBeNull()
                }
            }

            then("채널(revenue_type)별 알림 출력 건수를 지표로 남긴다") {
                printedCards() shouldBe printedBefore + 1.0
            }
        }

        `when`("리스너가 출력하지 못한 행이 남아 있으면") {
            reset()
            val id = insertPendingWithoutEvent(1002)
            firstSaleNotificationDispatcher.dispatchPending()

            then("주기 조회가 출력한다") {
                recordingNotificationOutput.messages() shouldHaveSize 1
                printedAt(1002).shouldNotBeNull()
            }

            then("알림 대기 행의 id를 멱등 키로 넘긴다") {
                recordingNotificationOutput.idempotencyKeys() shouldContainExactly listOf(id.toString())
            }
        }

        `when`("출력할 행이 없을 때 주기 조회가 돌면") {
            reset()
            firstSaleNotificationDispatcher.dispatchPending()

            then("아무것도 출력하지 않는다") {
                recordingNotificationOutput.messages() shouldHaveSize 0
            }
        }

        `when`("주기 조회 한 묶음(500행)보다 많은 행이 남아 있으면") {
            reset()
            insertPendingRows(501)
            firstSaleNotificationDispatcher.dispatchPending()

            then("가득 찬 묶음 다음 묶음까지 이어서 조회해 모두 출력한다") {
                recordingNotificationOutput.messages() shouldHaveSize 501
                unprintedCount() shouldBe 0L
            }
        }

        `when`("문구 재료가 깨진 행이 함께 남아 있으면") {
            reset()
            val broken = insertPendingWithoutEvent(1004)
            jdbcTemplate.update("UPDATE first_sale_notification SET payload = '{}'::jsonb WHERE id = ?", broken)
            insertPendingWithoutEvent(1005)
            firstSaleNotificationDispatcher.dispatchPending()

            then("깨진 행은 출력 기록 없이 남겨 다음 주기에 다시 시도하게 하고, 나머지 행은 출력한다") {
                recordingNotificationOutput.messages() shouldHaveSize 1
                printedAt(1004).shouldBeNull()
                printedAt(1005).shouldNotBeNull()
            }
        }

        `when`("출력에 실패하는 행이 한 묶음(500행)만큼 앞쪽에 쌓여 있으면") {
            reset()
            insertPendingRows(500)
            jdbcTemplate.update("UPDATE first_sale_notification SET payload = '{}'::jsonb")
            insertPendingWithoutEvent(1006)
            firstSaleNotificationDispatcher.dispatchPending()

            then("실패한 묶음을 다시 가져오지 않고 뒤의 행까지 이어 조회해 출력한다") {
                recordingNotificationOutput.messages() shouldHaveSize 1
                printedAt(1006).shouldNotBeNull()
                unprintedCount() shouldBe 500L
            }
        }

        `when`("출력 기록을 남기는 UPDATE가 실패하면") {
            reset()
            insertPendingWithoutEvent(1007)
            // 출력 기록(printed_at)을 남기는 UPDATE만 실패시킨다. 연결이 끊기는 것처럼 출력 쪽이 아니라 DB 쪽 작업이 실패하는 경우다.
            jdbcTemplate.execute(
                """
                CREATE OR REPLACE FUNCTION test_fail_mark_printed() RETURNS trigger AS $$
                BEGIN RAISE EXCEPTION 'injected failure'; END
                $$ LANGUAGE plpgsql
                """.trimIndent(),
            )
            jdbcTemplate.execute(
                "CREATE TRIGGER test_fail_mark_printed BEFORE UPDATE ON first_sale_notification FOR EACH ROW EXECUTE FUNCTION test_fail_mark_printed()",
            )
            try {
                firstSaleNotificationDispatcher.dispatchPending()
            } finally {
                jdbcTemplate.execute("DROP TRIGGER IF EXISTS test_fail_mark_printed ON first_sale_notification")
                jdbcTemplate.execute("DROP FUNCTION IF EXISTS test_fail_mark_printed()")
            }
            val printedWhileFailing = recordingNotificationOutput.messages().size
            firstSaleNotificationDispatcher.dispatchPending()

            then("기록하지 못한 행은 출력하지 않고 남겨 두었다가, 다음 주기 조회에서 한 번만 출력한다") {
                printedWhileFailing shouldBe 0
                recordingNotificationOutput.messages() shouldHaveSize 1
                printedAt(1007).shouldNotBeNull()
            }
        }

        `when`("출력이 checked 예외(IOException)를 던지면") {
            reset()
            insertPendingWithoutEvent(1008)
            // Spring은 기본으로 checked 예외에서는 롤백하지 않는다. 출력 기록을 먼저 하므로, 롤백되지 않으면 출력 없이 기록만 남는다.
            recordingNotificationOutput.failure = IOException("injected output failure")
            firstSaleNotificationDispatcher.dispatchPending()
            val unprintedAfterFailure = printedAt(1008) == null
            recordingNotificationOutput.failure = null
            firstSaleNotificationDispatcher.dispatchPending()

            then("출력 기록도 롤백해 누락 없이 다음 주기 조회에서 출력한다") {
                unprintedAfterFailure shouldBe true
                recordingNotificationOutput.messages() shouldHaveSize 1
                printedAt(1008).shouldNotBeNull()
            }
        }

        `when`("여러 스레드가 같은 행을 동시에 출력하려 하면") {
            reset()
            val id = insertPendingWithoutEvent(1003)
            val results = runConcurrently(threads = 8) { firstSaleNotificationPrinter.printIfPending(id) }

            then("행을 잠근 하나만 출력한다") {
                results.count { it } shouldBe 1
                recordingNotificationOutput.messages() shouldHaveSize 1
            }
        }
    }
})
