package com.assignment.revenue.notification.persistence

import com.assignment.revenue.notification.application.FirstSaleNotificationEnqueuer
import com.assignment.revenue.notification.persistence.dto.NotificationRow
import com.assignment.revenue.revenue.application.ingest.ApprovalsStoredEvent
import com.assignment.revenue.revenue.domain.RecordStatus
import com.assignment.revenue.revenue.persistence.RevenueIngestRepository
import com.assignment.revenue.support.TestcontainersConfiguration
import com.assignment.revenue.support.revenueRecord
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.queryForList
import org.springframework.transaction.IllegalTransactionStateException
import java.time.LocalDate
import java.time.OffsetDateTime

@SpringBootTest
@Import(TestcontainersConfiguration::class)
@ApplyExtension(SpringExtension::class)
class FirstSaleNotificationInsertRepositoryTest(
    private val revenueIngestRepository: RevenueIngestRepository,
    private val firstSaleNotificationInsertRepository: FirstSaleNotificationInsertRepository,
    private val firstSaleNotificationEnqueuer: FirstSaleNotificationEnqueuer,
    private val jdbcTemplate: JdbcTemplate,
) : BehaviorSpec({

    val receivedAt = OffsetDateTime.parse("2026-11-27T12:00:00+09:00")

    fun clearTransactionalTables() {
        jdbcTemplate.execute("TRUNCATE first_sale_notification, revenue")
    }

    given("매출 행이 저장되어 있을 때") {

        `when`("빈 목록을 넘기면") {
            clearTransactionalTables()

            then("빈 VALUES로 SQL 오류를 내지 않고 빈 결과를 돌려준다") {
                firstSaleNotificationInsertRepository.insertNotifications(emptyList()) shouldBe emptyList()
            }
        }

        `when`("알림 대기 행을 넣으면") {
            clearTransactionalTables()
            val ids = revenueIngestRepository.insertRecords(
                listOf(
                    revenueRecord(sourceTxnId = "N1", businessId = 1001),
                    revenueRecord(sourceTxnId = "N2", businessId = 1002),
                    revenueRecord(sourceTxnId = "N3", businessId = 1001),
                ),
                receivedAt,
            )
            revenueIngestRepository.insertRecords(
                listOf(revenueRecord(sourceTxnId = "N2", businessId = 1002, status = RecordStatus.CANCELED)),
                receivedAt,
            )

            fun key(sourceTxnId: String) = ids.keys.single { it.key.sourceTxnId == sourceTxnId }

            fun row(sourceTxnId: String, businessId: Long) = key(sourceTxnId).let {
                NotificationRow(businessId, LocalDate.parse("2026-11-27"), ids.getValue(it), it.key, 0, "{}")
            }

            val firstInsert = firstSaleNotificationInsertRepository.insertNotifications(listOf(row("N1", 1001), row("N2", 1002)))
            val secondInsert = firstSaleNotificationInsertRepository.insertNotifications(listOf(row("N3", 1001)))

            then("같은 키의 취소가 있는 승인과, 이미 행이 있는 사업장·영업일은 건너뛴다") {
                firstInsert.size shouldBe 1
                secondInsert shouldBe emptyList()
                jdbcTemplate.queryForList<Long>("SELECT revenue_id FROM first_sale_notification") shouldContainExactly
                    listOf(ids.getValue(key("N1")))
            }
        }

        `when`("같은 사업장·영업일 후보 가운데 배열 순서상 첫 승인에 같은 키의 취소가 있으면") {
            clearTransactionalTables()
            val ids = revenueIngestRepository.insertRecords(
                listOf("M1", "M2", "M3").map { revenueRecord(sourceTxnId = it, businessId = 1001) },
                receivedAt,
            )
            revenueIngestRepository.insertRecords(
                listOf(revenueRecord(sourceTxnId = "M1", businessId = 1001, status = RecordStatus.CANCELED)),
                receivedAt,
            )

            fun key(sourceTxnId: String) = ids.keys.single { it.key.sourceTxnId == sourceTxnId }

            fun row(sourceTxnId: String, requestIndex: Int) = key(sourceTxnId).let {
                NotificationRow(1001, LocalDate.parse("2026-11-27"), ids.getValue(it), it.key, requestIndex, "{}")
            }

            // 넘기는 순서와 상관없이 순번으로 고르는지 보려고 섞어서 넘긴다.
            val inserted = firstSaleNotificationInsertRepository.insertNotifications(listOf(row("M3", 2), row("M1", 0), row("M2", 1)))

            then("취소가 있는 승인을 거른 뒤 남은 후보 가운데 순번이 가장 작은 승인 하나만 넣는다") {
                inserted.size shouldBe 1
                jdbcTemplate.queryForList<Long>("SELECT revenue_id FROM first_sale_notification") shouldContainExactly
                    listOf(ids.getValue(key("M2")))
            }
        }

        `when`("알림 대기 행을 넣는 리스너를 트랜잭션 밖에서 부르면") {
            clearTransactionalTables()

            then("매출 행과 함께 커밋된다는 보장이 깨지므로 바로 실패한다") {
                shouldThrow<IllegalTransactionStateException> {
                    firstSaleNotificationEnqueuer.enqueue(ApprovalsStoredEvent(emptyList()))
                }
            }
        }
    }
})
