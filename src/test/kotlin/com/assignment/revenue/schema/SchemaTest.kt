package com.assignment.revenue.schema

import com.assignment.revenue.support.TestcontainersConfiguration
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate

@SpringBootTest
@Import(TestcontainersConfiguration::class)
@ApplyExtension(SpringExtension::class)
class SchemaTest(
    private val jdbcTemplate: JdbcTemplate,
) : BehaviorSpec({

    fun clearTransactionalTables() {
        jdbcTemplate.execute("TRUNCATE first_sale_notification, revenue, revenue_claim")
    }

    fun insertRevenue(source: String, sourceTxnId: String): Int =
        jdbcTemplate.update(
            """
            INSERT INTO revenue (business_id, revenue_type, source, source_txn_id, amount,
                                 transacted_at, business_date, raw_payload, received_at)
            VALUES (1001, 'CARD', ?, ?, 15000, '2026-11-27T09:14:05+09:00', '2026-11-27', '{}'::jsonb, clock_timestamp())
            ON CONFLICT (source, source_txn_id) DO NOTHING
            """.trimIndent(),
            source,
            sourceTxnId,
        )

    fun insertClaim(source: String, sourceTxnId: String): Int =
        jdbcTemplate.update(
            """
            INSERT INTO revenue_claim (claim_type, business_id, revenue_type, source, source_txn_id, amount,
                                       transacted_at, business_date, raw_payload, received_at)
            VALUES ('CANCEL', 1001, 'CARD', ?, ?, 15000, '2026-11-27T10:00:00+09:00', '2026-11-27', '{}'::jsonb, clock_timestamp())
            ON CONFLICT (source, source_txn_id, claim_type) DO NOTHING
            """.trimIndent(),
            source,
            sourceTxnId,
        )

    fun insertNotification(revenueId: Long): Int =
        jdbcTemplate.update(
            """
            INSERT INTO first_sale_notification (business_id, business_date, revenue_id, payload)
            VALUES (1001, '2026-11-27', ?, '{}'::jsonb)
            ON CONFLICT (business_id, business_date) DO NOTHING
            """.trimIndent(),
            revenueId,
        )

    given("Flyway가 마이그레이션을 적용한 DB에서") {

        `when`("적용 이력을 조회하면") {
            val history = jdbcTemplate.queryForList(
                "SELECT version, script, success FROM flyway_schema_history ORDER BY installed_rank",
            )

            then("V1~V3와 샘플 사업장 시드가 모두 성공으로 적용되어 있다") {
                history.map { it["script"] } shouldContainExactly listOf(
                    "V1__create_schema.sql",
                    "V2__insert_holidays_2026_2027.sql",
                    "V3__rename_business_id_to_id.sql",
                    "R__sample_business.sql",
                )
                history.map { it["success"] }.toSet() shouldBe setOf(true)
            }
        }

        `when`("공휴일을 연도별로 세면") {
            val counts = jdbcTemplate.queryForList(
                "SELECT EXTRACT(YEAR FROM holiday_date)::int AS year, count(*) AS days FROM holiday GROUP BY 1 ORDER BY 1",
            ).associate { (it["year"] as Int) to (it["days"] as Long) }

            then("2026년은 22일, 2027년은 24일이다") {
                counts shouldBe mapOf(2026 to 22L, 2027 to 24L)
            }
        }

        `when`("연말과 연초 경계의 공휴일을 조회하면") {
            val dates = jdbcTemplate.queryForList(
                "SELECT holiday_date::text FROM holiday WHERE holiday_date BETWEEN '2026-12-20' AND '2027-01-10' ORDER BY 1",
                String::class.java,
            )

            then("2026-12-25와 2027-01-01이 들어 있다") {
                dates shouldContainExactly listOf("2026-12-25", "2027-01-01")
            }
        }

        `when`("샘플 사업장을 조회하면") {
            val names = jdbcTemplate.queryForList("SELECT id, name FROM business ORDER BY id")
                .associate { (it["id"] as Long) to (it["name"] as String) }

            then("과제 샘플의 상호명 세 건이 들어 있다") {
                names shouldBe mapOf(1001L to "맛집식당", 1002L to "동네분식", 1003L to "한강치킨")
            }
        }

        `when`("같은 승인을 두 번 넣으면") {
            clearTransactionalTables()
            val results = listOf(insertRevenue("SHINHAN", "50001"), insertRevenue("SHINHAN", "50001"))

            then("두 번째는 유일 제약 때문에 들어가지 않는다") {
                results shouldContainExactly listOf(1, 0)
            }
        }

        `when`("같은 키의 승인과 취소를 넣으면") {
            clearTransactionalTables()
            val results = listOf(insertRevenue("KB", "50002"), insertClaim("KB", "50002"), insertClaim("KB", "50002"))

            then("승인과 취소는 각자 테이블에 한 번씩만 들어간다") {
                results shouldContainExactly listOf(1, 1, 0)
            }
        }

        `when`("같은 사업장·영업일의 알림 대기 행을 두 번 넣으면") {
            clearTransactionalTables()
            insertRevenue("SHINHAN", "50001")
            insertRevenue("BAEMIN", "B2KX9900123")
            val ids = jdbcTemplate.queryForList("SELECT id FROM revenue ORDER BY id", Long::class.java).filterNotNull()
            val results = listOf(insertNotification(ids[0]), insertNotification(ids[1]))

            then("사업장·영업일마다 한 행만 생긴다") {
                results shouldContainExactly listOf(1, 0)
            }
        }

        `when`("정해진 값 목록에 없는 값을 넣으면") {
            clearTransactionalTables()

            then("revenue_type은 CHECK 제약으로 막힌다") {
                shouldThrow<DataIntegrityViolationException> {
                    jdbcTemplate.update(
                        """
                        INSERT INTO revenue (business_id, revenue_type, source, source_txn_id, amount,
                                             transacted_at, business_date, raw_payload, received_at)
                        VALUES (1001, 'UNKNOWN', 'SHINHAN', 'X1', 1000, now(), '2026-11-27', '{}'::jsonb, now())
                        """.trimIndent(),
                    )
                }
            }

            then("claim_type은 CANCEL만 받는다") {
                shouldThrow<DataIntegrityViolationException> {
                    jdbcTemplate.update(
                        """
                        INSERT INTO revenue_claim (claim_type, business_id, revenue_type, source, source_txn_id, amount,
                                                   transacted_at, business_date, raw_payload, received_at)
                        VALUES ('REFUND', 1001, 'CARD', 'SHINHAN', 'X1', 1000, now(), '2026-11-27', '{}'::jsonb, now())
                        """.trimIndent(),
                    )
                }
            }
        }

        `when`("입금예정일 보강 상태와 함께 쓰는 컬럼을 어긋나게 바꾸면") {
            clearTransactionalTables()
            insertRevenue("SHINHAN", "50001")

            then("DONE인데 입금예정일이 없으면 막힌다") {
                shouldThrow<DataIntegrityViolationException> {
                    jdbcTemplate.update("UPDATE revenue SET deposit_status = 'DONE'")
                }
            }

            then("WAITING_CALENDAR인데 기다리는 연도가 없으면 막힌다") {
                shouldThrow<DataIntegrityViolationException> {
                    jdbcTemplate.update("UPDATE revenue SET deposit_status = 'WAITING_CALENDAR'")
                }
            }

            then("기다리는 연도를 함께 적으면 바뀐다") {
                jdbcTemplate.update("UPDATE revenue SET deposit_status = 'WAITING_CALENDAR', deposit_waiting_year = 2028") shouldBe 1
            }
        }

        `when`("폴링에 쓰는 인덱스를 조회하면") {
            val indexes = jdbcTemplate.queryForList(
                "SELECT indexname, indexdef FROM pg_indexes WHERE schemaname = 'public'",
            ).associate { (it["indexname"] as String) to (it["indexdef"] as String) }

            then("보강 대기, 달력 대기, 출력 대기 행만 담는 부분 인덱스가 있다") {
                indexes.keys shouldContainAll listOf(
                    "ix_revenue_deposit_pending",
                    "ix_revenue_deposit_waiting_calendar",
                    "ix_revenue_claim_deposit_pending",
                    "ix_revenue_claim_deposit_waiting_calendar",
                    "ix_first_sale_unprinted",
                )
                indexes.getValue("ix_revenue_deposit_pending") shouldContain "WHERE"
                indexes.getValue("ix_first_sale_unprinted") shouldContain "printed_at IS NULL"
            }
        }
    }
})
