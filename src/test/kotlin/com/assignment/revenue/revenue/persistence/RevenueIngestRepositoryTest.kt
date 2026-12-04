package com.assignment.revenue.revenue.persistence

import com.assignment.revenue.revenue.domain.RecordKey
import com.assignment.revenue.revenue.domain.RecordStatus
import com.assignment.revenue.revenue.domain.RevenueRowKey
import com.assignment.revenue.revenue.persistence.dto.NotificationRow
import com.assignment.revenue.support.TestcontainersConfiguration
import com.assignment.revenue.support.revenueRecord
import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import java.time.LocalDate
import java.time.OffsetDateTime

@SpringBootTest
@Import(TestcontainersConfiguration::class)
@ApplyExtension(SpringExtension::class)
class RevenueIngestRepositoryTest(
    private val revenueIngestRepository: RevenueIngestRepository,
    private val jdbcTemplate: JdbcTemplate,
) : BehaviorSpec({

    val mapper = JsonMapper.builder().build()
    val receivedAt = OffsetDateTime.parse("2026-11-27T12:00:00+09:00")

    fun clearTransactionalTables() {
        jdbcTemplate.execute("TRUNCATE first_sale_notification, revenue")
    }

    fun count(table: String): Long = checkNotNull(jdbcTemplate.queryForObject("SELECT count(*) FROM $table", Long::class.java))

    given("매출 테이블이 비어 있을 때") {

        `when`("빈 목록을 넘기면") {
            clearTransactionalTables()

            then("빈 VALUES로 SQL 오류를 내지 않고 빈 결과를 돌려준다") {
                revenueIngestRepository.insertRecords(emptyList(), receivedAt) shouldBe emptyMap()
                revenueIngestRepository.findStoredRecords(emptyList()) shouldBe emptyMap()
                revenueIngestRepository.insertNotifications(emptyList()) shouldBe emptyList()
            }
        }

        `when`("이미 있는 키와 새 키의 승인을 함께 넣으면") {
            clearTransactionalTables()
            revenueIngestRepository.insertRecords(listOf(revenueRecord(sourceTxnId = "A1")), receivedAt)
            val inserted = revenueIngestRepository.insertRecords(
                listOf(revenueRecord(sourceTxnId = "A1"), revenueRecord(sourceTxnId = "A2")),
                receivedAt,
            )

            then("새로 들어간 키만 id와 함께 돌려준다") {
                inserted.keys.toList() shouldContainExactly listOf(RevenueRowKey(RecordKey("SHINHAN", "A2"), RecordStatus.APPROVED))
                count("revenue") shouldBe 2L
            }
        }

        `when`("저장된 승인과 들어온 원문을 비교하면") {
            clearTransactionalTables()
            val stored = revenueRecord(sourceTxnId = "A1", extra = mapOf("authorization_number" to "30012345"))
            revenueIngestRepository.insertRecords(listOf(stored), receivedAt)
            // 같은 내용을 키 순서만 바꿔 보낸 원문
            val reordered = revenueRecord(
                sourceTxnId = "A1",
                payload = mapper.readTree(
                    """
                    {"authorization_number": "30012345", "business_date": "2026-11-27",
                     "transacted_at": "2026-11-27T09:14:05+09:00", "amount": 15000, "status": "APPROVED",
                     "source_txn_id": "A1", "source": "SHINHAN", "revenue_type": "CARD", "business_id": 1001}
                    """.trimIndent(),
                ) as ObjectNode,
            )
            val changed = revenueRecord(sourceTxnId = "A1", amount = 99999, extra = mapOf("authorization_number" to "30012345"))

            then("jsonb로 비교하므로 키 순서는 무시하고 값이 다르면 다르다고 돌려준다") {
                revenueIngestRepository.findStoredRecords(listOf(reordered)) shouldBe mapOf(RevenueRowKey(RecordKey("SHINHAN", "A1"), RecordStatus.APPROVED) to true)
                revenueIngestRepository.findStoredRecords(listOf(changed)) shouldBe mapOf(RevenueRowKey(RecordKey("SHINHAN", "A1"), RecordStatus.APPROVED) to false)
            }

            then("저장되지 않은 키는 결과에 없다") {
                revenueIngestRepository.findStoredRecords(listOf(revenueRecord(sourceTxnId = "NONE"))) shouldBe emptyMap()
            }
        }

        `when`("같은 취소를 두 번 넣으면") {
            clearTransactionalTables()
            val cancel = revenueRecord(sourceTxnId = "C1", status = RecordStatus.CANCELED)
            val first = revenueIngestRepository.insertRecords(listOf(cancel), receivedAt)
            val second = revenueIngestRepository.insertRecords(listOf(cancel), receivedAt)

            then("status CANCELED인 행으로 한 번만 들어간다") {
                val canceled = RevenueRowKey(RecordKey("SHINHAN", "C1"), RecordStatus.CANCELED)
                first.keys shouldBe setOf(canceled)
                second shouldBe emptyMap()
                jdbcTemplate.queryForList("SELECT status FROM revenue", String::class.java) shouldContainExactly listOf("CANCELED")
                revenueIngestRepository.findStoredRecords(listOf(cancel)) shouldBe mapOf(canceled to true)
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

            val firstInsert = revenueIngestRepository.insertNotifications(listOf(row("N1", 1001), row("N2", 1002)))
            val secondInsert = revenueIngestRepository.insertNotifications(listOf(row("N3", 1001)))

            then("같은 키의 취소가 있는 승인과, 이미 행이 있는 사업장·영업일은 건너뛴다") {
                firstInsert.size shouldBe 1
                secondInsert shouldBe emptyList()
                jdbcTemplate.queryForList("SELECT revenue_id FROM first_sale_notification", Long::class.java) shouldContainExactly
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
            val inserted = revenueIngestRepository.insertNotifications(listOf(row("M3", 2), row("M1", 0), row("M2", 1)))

            then("취소가 있는 승인을 거른 뒤 남은 후보 가운데 순번이 가장 작은 승인 하나만 넣는다") {
                inserted.size shouldBe 1
                jdbcTemplate.queryForList("SELECT revenue_id FROM first_sale_notification", Long::class.java) shouldContainExactly
                    listOf(ids.getValue(key("M2")))
            }
        }
    }
})
