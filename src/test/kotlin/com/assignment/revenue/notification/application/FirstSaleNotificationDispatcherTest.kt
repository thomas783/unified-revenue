package com.assignment.revenue.notification.application

import com.assignment.revenue.common.KST
import com.assignment.revenue.revenue.application.ingest.RevenueIngestWriter
import com.assignment.revenue.support.RecordingNotificationOutput
import com.assignment.revenue.support.RecordingNotificationOutputConfiguration
import com.assignment.revenue.support.TestcontainersConfiguration
import com.assignment.revenue.support.revenueRecord
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds

// 테스트에서는 주기 작업이 꺼져 있으므로(src/test/resources/config/application.yaml), 커밋 직후 출력과 주기 조회를 따로 시험한다.
@SpringBootTest
@Import(TestcontainersConfiguration::class, RecordingNotificationOutputConfiguration::class)
@ApplyExtension(SpringExtension::class)
class FirstSaleNotificationDispatcherTest(
    private val revenueIngestWriter: RevenueIngestWriter,
    private val firstSaleNotificationDispatcher: FirstSaleNotificationDispatcher,
    private val firstSaleNotificationPrinter: FirstSaleNotificationPrinter,
    private val recordingNotificationOutput: RecordingNotificationOutput,
    private val jdbcTemplate: JdbcTemplate,
    private val meterRegistry: MeterRegistry,
) : BehaviorSpec({

    val today = LocalDate.now(KST).toString()

    fun reset() {
        jdbcTemplate.execute("TRUNCATE first_sale_notification, revenue")
        recordingNotificationOutput.clear()
    }

    fun printedAt(businessId: Long): OffsetDateTime? = jdbcTemplate.queryForList(
        "SELECT printed_at FROM first_sale_notification WHERE business_id = ?",
        OffsetDateTime::class.java,
        businessId,
    ).firstOrNull()

    // 이벤트 없이 출력 대기 행만 만든다. 커밋 직후 프로세스가 멈춰 리스너가 실행되지 못한 상황과 같다.
    fun insertPendingWithoutEvent(businessId: Long): Long {
        val revenueId = checkNotNull(
            jdbcTemplate.queryForObject(
                """
                INSERT INTO revenue (business_id, revenue_type, source, source_txn_id, status, amount,
                                     transacted_at, business_date, raw_payload, received_at)
                VALUES (?, 'CARD', 'SHINHAN', ?, 'APPROVED', 15000, ?::timestamptz, ?::date, '{}'::jsonb, clock_timestamp())
                RETURNING id
                """.trimIndent(),
                Long::class.java,
                businessId,
                "P$businessId",
                "${today}T09:14:05+09:00",
                today,
            ),
        )
        return checkNotNull(
            jdbcTemplate.queryForObject(
                """
                INSERT INTO first_sale_notification (business_id, business_date, revenue_id, payload)
                VALUES (?, ?::date, ?, ?::jsonb)
                RETURNING id
                """.trimIndent(),
                Long::class.java,
                businessId,
                today,
                revenueId,
                """{"business_name": "사업장 $businessId", "transacted_time": "09:14", "channel_name": "신한카드", "amount": 15000}""",
            ),
        )
    }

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

        `when`("여러 스레드가 같은 행을 동시에 출력하려 하면") {
            reset()
            val id = insertPendingWithoutEvent(1003)
            val threads = 8
            val start = CountDownLatch(1)
            val executor = Executors.newFixedThreadPool(threads)
            val results = try {
                val futures = (1..threads).map {
                    executor.submit(Callable { start.await(); firstSaleNotificationPrinter.printIfPending(id) })
                }
                start.countDown()
                futures.map { it.get() }
            } finally {
                executor.shutdown()
            }

            then("행을 잠근 하나만 출력한다") {
                results.count { it } shouldBe 1
                recordingNotificationOutput.messages() shouldHaveSize 1
            }
        }
    }
})
