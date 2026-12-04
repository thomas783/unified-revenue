package com.assignment.revenue.revenue.api

import com.assignment.revenue.support.FixedClockConfiguration
import com.assignment.revenue.support.TestcontainersConfiguration
import com.assignment.revenue.support.runConcurrently
import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldContainOnly
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.queryForList
import org.springframework.jdbc.core.queryForObject
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration::class, FixedClockConfiguration::class)
@ApplyExtension(SpringExtension::class)
class RevenueIngestApiTest(
    private val jdbcTemplate: JdbcTemplate,
    private val meterRegistry: MeterRegistry,
    @LocalServerPort private val port: Int,
) : BehaviorSpec({

    val mapper = JsonMapper.builder().build()
    val http = HttpClient.newHttpClient()

    fun post(body: String): HttpResponse<String> =
        http.send(
            HttpRequest.newBuilder(URI.create("http://localhost:$port/api/v1/revenues"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build(),
            HttpResponse.BodyHandlers.ofString(),
        )

    fun sampleRecords(): String {
        val files = listOf(
            "2-1-card.json", "2-2-baemin.json", "2-3-coupang-eats.json", "2-4-yogiyo.json", "2-5-naver-smartstore.json",
        )
        val all = mapper.createArrayNode()
        files.forEach { file ->
            val text = checkNotNull(javaClass.getResource("/fixtures/sample/$file")).readText()
            mapper.readTree(text).values().forEach { all.add(it) }
        }
        return mapper.writeValueAsString(all)
    }

    fun record(
        businessId: Long,
        source: String,
        sourceTxnId: String,
        status: String = "APPROVED",
        amount: Long = 10000,
        businessDate: String = "2026-11-27",
    ): String = """
        {"business_id": $businessId, "revenue_type": "CARD", "source": "$source", "source_txn_id": "$sourceTxnId",
         "status": "$status", "amount": $amount, "transacted_at": "${businessDate}T10:00:00+09:00",
         "business_date": "$businessDate"}
    """.trimIndent()

    fun array(vararg records: String) = records.joinToString(prefix = "[", postfix = "]", separator = ",")

    fun summary(response: HttpResponse<String>): JsonNode = mapper.readTree(response.body())["summary"]

    fun results(response: HttpResponse<String>): List<String> =
        mapper.readTree(response.body())["results"].values().map { it["result"].stringValue() }

    fun count(table: String): Long = checkNotNull(jdbcTemplate.queryForObject<Long>("SELECT count(*) FROM $table"))

    /** revenue에서 승인(APPROVED)이나 취소(CANCELED) 행만 센다. */
    fun countRows(status: String): Long =
        checkNotNull(jdbcTemplate.queryForObject<Long>("SELECT count(*) FROM revenue WHERE status = ?", status))

    fun counter(name: String, vararg tags: String): Double = meterRegistry.find(name).tags(*tags).counter()?.count() ?: 0.0

    fun clearTransactionalTables() {
        jdbcTemplate.execute("TRUNCATE first_sale_notification, revenue")
    }

    fun notifiedSourceTxnIds(): List<String> = jdbcTemplate.queryForList<String>(
        "SELECT r.source_txn_id FROM first_sale_notification n JOIN revenue r ON r.id = n.revenue_id ORDER BY n.id",
    ).filterNotNull()

    // table에 대한 INSERT 문이 처음 failures번은 데드락 오류(40P01)를 내게 해 잠금 충돌을 흉내 낸다.
    // 시퀀스는 트랜잭션이 롤백되어도 되돌아가지 않으므로 시도 횟수를 셀 수 있다.
    fun <T> withInjectedDeadlocks(failures: Int, table: String = "revenue", block: () -> T): T {
        jdbcTemplate.execute("CREATE SEQUENCE test_deadlock_attempts")
        jdbcTemplate.execute(
            """
            CREATE OR REPLACE FUNCTION test_inject_deadlock() RETURNS trigger AS $$
            BEGIN
                IF nextval('test_deadlock_attempts') <= $failures THEN
                    RAISE EXCEPTION 'injected deadlock' USING ERRCODE = '40P01';
                END IF;
                RETURN NULL;
            END
            $$ LANGUAGE plpgsql
            """.trimIndent(),
        )
        jdbcTemplate.execute(
            "CREATE TRIGGER test_inject_deadlock BEFORE INSERT ON $table FOR EACH STATEMENT EXECUTE FUNCTION test_inject_deadlock()",
        )
        return try {
            block()
        } finally {
            jdbcTemplate.execute("DROP TRIGGER IF EXISTS test_inject_deadlock ON $table")
            jdbcTemplate.execute("DROP FUNCTION IF EXISTS test_inject_deadlock()")
            jdbcTemplate.execute("DROP SEQUENCE IF EXISTS test_deadlock_attempts")
        }
    }

    given("샘플 사업장이 있고 오늘이 2026-11-27일 때") {

        `when`("과제 샘플 14건을 원문 그대로 한 번에 보내면") {
            clearTransactionalTables()
            val response = post(sampleRecords())

            then("승인 10건과 취소 3건이 저장되고, 배열 안에서 반복된 50001은 중복으로 응답한다") {
                response.statusCode() shouldBe 200
                summary(response)["created"].intValue() shouldBe 13
                summary(response)["duplicate"].intValue() shouldBe 1
                summary(response)["conflict"].intValue() shouldBe 0
                summary(response)["invalid"].intValue() shouldBe 0
                countRows("APPROVED") shouldBe 10L
                countRows("CANCELED") shouldBe 3L
            }

            then("card_number는 원문에도 저장하지 않는다") {
                val payload = jdbcTemplate.queryForObject<String>(
                    "SELECT raw_payload::text FROM revenue WHERE source = 'SHINHAN' AND source_txn_id = '50001'",
                )
                mapper.readTree(payload).has("card_number") shouldBe false
            }

            then("오늘 영업일의 사업장마다 첫 승인으로 알림 대기 행이 하나씩 생긴다") {
                val rows = jdbcTemplate.queryForList(
                    """
                    SELECT n.business_id, r.source_txn_id, n.payload::text AS payload
                    FROM first_sale_notification n JOIN revenue r ON r.id = n.revenue_id
                    ORDER BY n.business_id
                    """.trimIndent(),
                )
                rows.map { it["business_id"] } shouldContainExactly listOf(1001L, 1002L, 1003L)
                rows.map { it["source_txn_id"] } shouldContainExactly listOf("50001", "T2KX9900201", "50004")
                mapper.readTree(rows[0]["payload"] as String) shouldBe mapper.readTree(
                    """{"business_name": "맛집식당", "transacted_time": "09:14", "channel_name": "신한카드", "amount": 15000}""",
                )
                mapper.readTree(rows[1]["payload"] as String)["channel_name"].stringValue() shouldBe "배달의민족"
            }

            then("채널(revenue_type)과 결과별 적재 건수와 알림 대기 행 생성 건수를 지표로 남긴다") {
                counter("revenue.ingest.records", "revenue_type", "CARD", "result", "created") shouldBe 4.0
                counter("revenue.ingest.records", "revenue_type", "CARD", "result", "duplicate") shouldBe 1.0
                counter("revenue.ingest.records", "revenue_type", "DELIVERY_APP", "result", "created") shouldBe 7.0
                counter("revenue.ingest.records", "revenue_type", "ONLINE_SHOPPING", "result", "created") shouldBe 2.0
                counter("first.sale.notifications.enqueued") shouldBe 3.0
            }
        }

        `when`("같은 샘플을 다시 보내면") {
            clearTransactionalTables()
            post(sampleRecords())
            val response = post(sampleRecords())

            then("모두 중복으로 응답하고 새로 저장되거나 알림 대기 행이 늘지 않는다") {
                summary(response)["duplicate"].intValue() shouldBe 14
                countRows("APPROVED") shouldBe 10L
                countRows("CANCELED") shouldBe 3L
                count("first_sale_notification") shouldBe 3L
            }
        }

        `when`("같은 키로 금액만 다른 승인을 보내면") {
            clearTransactionalTables()
            post(array(record(1001, "SHINHAN", "70001", amount = 10000)))
            val response = post(array(record(1001, "SHINHAN", "70001", amount = 99999)))

            then("충돌로 응답하고 저장된 행은 바꾸지 않는다") {
                results(response) shouldContainExactly listOf("CONFLICT")
                jdbcTemplate.queryForObject<Long>("SELECT amount FROM revenue WHERE source_txn_id = '70001'") shouldBe 10000L
            }
        }

        `when`("status가 정해진 값이 아닌 레코드가 섞여 있으면") {
            clearTransactionalTables()
            val response = post(array(record(1001, "SHINHAN", "70002"), record(1001, "SHINHAN", "70003", status = "PENDING")))

            then("그 레코드만 INVALID로 응답하고 나머지는 저장한다") {
                response.statusCode() shouldBe 200
                results(response) shouldContainExactly listOf("CREATED", "INVALID")
                mapper.readTree(response.body())["results"][1]["reason"].stringValue() shouldContain "status"
                // 응답 키는 전역 이름 규칙(SNAKE_CASE)으로 요청 형식과 같게 나온다.
                mapper.readTree(response.body())["results"][1]["source_txn_id"].stringValue() shouldBe "70003"
                countRows("APPROVED") shouldBe 1L
            }
        }

        `when`("DB에 그대로 저장할 수 없는 값을 가진 레코드가 정상 레코드와 함께 오면") {
            clearTransactionalTables()

            // NUL과 짝 없는 서로게이트는 JSON 이스케이프로 보내야 서버에 그대로 도착하므로 raw string으로 원문을 쓴다.
            fun raw(
                sourceTxnId: String,
                source: String = "SHINHAN",
                transactedAt: String = "2026-11-20T10:00:00+09:00",
                businessDate: String = "2026-11-20",
                extra: String = "",
            ): String = """
                {"business_id": 1001, "revenue_type": "CARD", "source": "$source", "source_txn_id": "$sourceTxnId",
                 "status": "APPROVED", "amount": 1000, "transacted_at": "$transactedAt", "business_date": "$businessDate"$extra}
            """.trimIndent()

            val response = post(
                array(
                    raw("OK-1"),
                    raw("BAD-SOURCE", source = "S".repeat(31)),
                    raw("BAD-TXN-" + "X".repeat(93)),
                    raw("BAD-NUL-VALUE", extra = """, "memo": "a\u0000b""""),
                    raw("BAD-NUL-KEY", extra = """, "k\u0000": 1"""),
                    raw("""BAD-NUL-TXN\u0000"""),
                    raw("BAD-SURROGATE-VALUE", extra = """, "memo": "a\uD800b""""),
                    raw("""BAD-SURROGATE-TXN\uD800"""),
                    raw("BAD-BUSINESS-DATE", businessDate = "+5874898-01-01"),
                    raw("BAD-TRANSACTED-AT", transactedAt = "+300000-01-01T00:00:00+09:00"),
                    raw("OK-CARD-NUMBER-NUL", extra = """, "card_number": "1111\u0000""""),
                    // 컬럼 길이 경계. PostgreSQL은 코드 포인트로 세므로 이모지 30개는 30자다.
                    raw("OK-SOURCE-30-EMOJI", source = "😀".repeat(30)),
                    raw("OK-TXN-" + "X".repeat(93)),
                ),
            )

            then("그 레코드들만 INVALID로 응답하고 정상 레코드는 원문 그대로 저장한다") {
                response.statusCode() shouldBe 200
                results(response) shouldContainExactly listOf("CREATED") + List(9) { "INVALID" } + List(3) { "CREATED" }
                val reasons = mapper.readTree(response.body())["results"].values().map { it["reason"]?.stringValue() }
                reasons[1].shouldNotBeNull() shouldContain "source"
                reasons[2].shouldNotBeNull() shouldContain "source_txn_id"
                reasons[3].shouldNotBeNull() shouldContain "memo"
                reasons[8].shouldNotBeNull() shouldContain "business_date"
                reasons[9].shouldNotBeNull() shouldContain "transacted_at"
                // 저장하지 않는 card_number에 든 문자는 문제 삼지 않는다.
                jdbcTemplate.queryForList<String>("SELECT source_txn_id FROM revenue") shouldContainExactlyInAnyOrder
                    listOf("OK-1", "OK-CARD-NUMBER-NUL", "OK-SOURCE-30-EMOJI", "OK-TXN-" + "X".repeat(93))
                jdbcTemplate.queryForObject<String>(
                    "SELECT source FROM revenue WHERE source_txn_id = 'OK-SOURCE-30-EMOJI'",
                ) shouldBe "😀".repeat(30)
            }
        }

        `when`("취소가 먼저 오고 같은 키의 승인이 나중에 오면") {
            clearTransactionalTables()
            post(array(record(2001, "SHINHAN", "70004", status = "CANCELED")))
            val response = post(array(record(2001, "SHINHAN", "70004")))

            then("승인도 저장하지만 알림 대기 행은 만들지 않는다") {
                results(response) shouldContainExactly listOf("CREATED")
                countRows("APPROVED") shouldBe 1L
                countRows("CANCELED") shouldBe 1L
                count("first_sale_notification") shouldBe 0L
            }
        }

        `when`("사업장 테이블에 없는 사업장의 오늘 첫 승인이 오면") {
            clearTransactionalTables()
            post(array(record(2002, "SHINHAN", "70005")))

            then("상호명 자리에 대체 문구를 넣는다") {
                val payload = jdbcTemplate.queryForObject<String>("SELECT payload::text FROM first_sale_notification")
                mapper.readTree(payload)["business_name"].stringValue() shouldBe "사업장 2002"
            }
        }

        `when`("지난 영업일, 0원, 네이버 배송비 승인만 오면") {
            clearTransactionalTables()
            fun skipped(reason: String) = counter("first.sale.notifications.skipped", "reason", reason)
            val skippedBefore = listOf("not_today", "non_positive_amount", "not_eligible").associateWith(::skipped)
            post(
                array(
                    record(2003, "SHINHAN", "70006", businessDate = "2026-11-26"),
                    record(2004, "SHINHAN", "70007", amount = 0),
                    """
                    {"business_id": 2005, "revenue_type": "ONLINE_SHOPPING", "source": "NAVER_SMARTSTORE",
                     "source_txn_id": "70008", "status": "APPROVED", "amount": 3000,
                     "transacted_at": "2026-11-27T00:00:00+09:00", "business_date": "2026-11-27", "product_type": "DELIVERY"}
                    """.trimIndent(),
                ),
            )

            then("모두 저장하지만 알림 대기 행은 만들지 않는다") {
                countRows("APPROVED") shouldBe 3L
                count("first_sale_notification") shouldBe 0L
            }

            then("알림 후보에서 뺀 승인을 이유별로 센다") {
                skippedBefore.forEach { (reason, before) -> skipped(reason) shouldBe before + 1.0 }
            }
        }

        `when`("한 요청에 1,001건을 보내면") {
            val response = post(array(*Array(1_001) { record(1001, "SHINHAN", "L$it") }))

            then("요청 전체를 400으로 거부한다") {
                response.statusCode() shouldBe 400
            }
        }

        `when`("본문이 배열이 아니면") {
            val response = post(record(1001, "SHINHAN", "70009"))

            then("400으로 거부한다") {
                response.statusCode() shouldBe 400
            }
        }

        `when`("빈 배열을 보내면") {
            val response = post("[]")

            then("200으로 응답하고 모든 건수가 0이다") {
                response.statusCode() shouldBe 200
                summary(response) shouldBe mapper.readTree("""{"created": 0, "duplicate": 0, "conflict": 0, "invalid": 0}""")
                results(response) shouldBe emptyList()
            }
        }

        `when`("JSON 문법이 틀린 본문을 보내면") {
            clearTransactionalTables()
            val response = post("""[{"business_id": 1001, "source": "SHINHAN",""")

            then("400으로 거부하고 아무것도 저장하지 않는다") {
                response.statusCode() shouldBe 400
                countRows("APPROVED") shouldBe 0L
            }
        }

        `when`("같은 요청 안에 같은 키로 내용이 다른 승인이 두 번 오면") {
            clearTransactionalTables()
            val response = post(
                array(record(1001, "SHINHAN", "80001", amount = 10000), record(1001, "SHINHAN", "80001", amount = 20000)),
            )

            then("배열 순서상 첫 레코드를 저장하고 둘째는 충돌로 응답한다") {
                results(response) shouldContainExactly listOf("CREATED", "CONFLICT")
                jdbcTemplate.queryForObject<Long>("SELECT amount FROM revenue WHERE source_txn_id = '80001'") shouldBe 10000L
            }
        }

        // 채널 필드 밖의 필드도 원문으로 저장하므로, 소수 필드를 덧붙여 원문 보존과 중복 판정을 본다.
        fun recordWithDecimal(sourceTxnId: String, field: String, value: String) = """
            {"business_id": 1001, "revenue_type": "CARD", "source": "SHINHAN", "source_txn_id": "$sourceTxnId",
             "status": "APPROVED", "amount": 10000, "transacted_at": "2026-11-27T10:00:00+09:00",
             "business_date": "2026-11-27", "$field": $value}
        """.trimIndent()

        `when`("소수가 든 레코드를 보내면") {
            clearTransactionalTables()
            post(array(recordWithDecimal("80021", "fee_rate", "0.12345678901234567890"), recordWithDecimal("80022", "discount", "1.10")))

            then("자릿수를 잃거나 표기를 바꾸지 않고 원문 그대로 저장한다") {
                jdbcTemplate.queryForObject<String>("SELECT raw_payload ->> 'fee_rate' FROM revenue WHERE source_txn_id = '80021'") shouldBe
                    "0.12345678901234567890"
                jdbcTemplate.queryForObject<String>("SELECT raw_payload ->> 'discount' FROM revenue WHERE source_txn_id = '80022'") shouldBe
                    "1.10"
            }
        }

        `when`("같은 레코드를 숫자 표기만 바꿔(1, 1.0, 1.00) 같은 요청과 다음 요청에 다시 보내면") {
            clearTransactionalTables()
            val first = post(array(recordWithDecimal("80023", "discount", "1"), recordWithDecimal("80023", "discount", "1.0")))
            val next = post(array(recordWithDecimal("80023", "discount", "1.00")))

            then("저장된 행과 비교할 때처럼 숫자를 값으로 비교해, 같은 요청 안에서도 다음 요청에서도 중복으로 응답한다") {
                results(first) shouldContainExactly listOf("CREATED", "DUPLICATE")
                results(next) shouldContainExactly listOf("DUPLICATE")
            }
        }

        `when`("같은 요청에 승인과 같은 키의 취소가 함께 오면") {
            clearTransactionalTables()
            val response = post(array(record(2006, "SHINHAN", "80002"), record(2006, "SHINHAN", "80002", status = "CANCELED")))

            then("둘 다 저장하지만 알림 대기 행은 만들지 않는다") {
                results(response) shouldContainExactly listOf("CREATED", "CREATED")
                countRows("APPROVED") shouldBe 1L
                countRows("CANCELED") shouldBe 1L
                count("first_sale_notification") shouldBe 0L
            }
        }

        `when`("같은 사업장의 오늘 첫 승인에 같은 요청의 취소가 있고 뒤에 다른 승인이 있으면") {
            clearTransactionalTables()
            post(
                array(
                    record(2007, "SHINHAN", "80011", status = "CANCELED"),
                    record(2007, "SHINHAN", "80011"),
                    record(2007, "KB", "80012"),
                ),
            )

            then("취소된 승인은 건너뛰고 다음 승인으로 알림 대기 행을 만든다") {
                notifiedSourceTxnIds() shouldContainExactly listOf("80012")
            }
        }

        `when`("같은 사업장의 오늘 첫 승인에 이전 요청의 취소가 있고 뒤에 다른 승인이 있으면") {
            clearTransactionalTables()
            post(array(record(2008, "SHINHAN", "80013", status = "CANCELED")))
            post(array(record(2008, "SHINHAN", "80013"), record(2008, "KB", "80014")))

            then("취소된 승인은 건너뛰고 다음 승인으로 알림 대기 행을 만든다") {
                notifiedSourceTxnIds() shouldContainExactly listOf("80014")
            }
        }

        `when`("같은 취소를 다시 보내거나 같은 키로 내용이 다른 취소를 보내면") {
            clearTransactionalTables()
            post(array(record(1001, "SHINHAN", "80003", status = "CANCELED")))
            val again = post(array(record(1001, "SHINHAN", "80003", status = "CANCELED")))
            val changed = post(array(record(1001, "SHINHAN", "80003", status = "CANCELED", amount = 99999)))

            then("다시 보낸 취소는 중복, 내용이 다른 취소는 충돌로 응답하고 취소 행은 하나만 남는다") {
                results(again) shouldContainExactly listOf("DUPLICATE")
                results(changed) shouldContainExactly listOf("CONFLICT")
                countRows("CANCELED") shouldBe 1L
            }
        }

        `when`("이미 알림 대기 행이 있는 사업장·영업일에 다른 승인이 오면") {
            clearTransactionalTables()
            post(array(record(1001, "SHINHAN", "80004")))
            val response = post(array(record(1001, "KB", "80005")))

            then("승인은 저장하지만 대기 행을 더 만들지 않는다") {
                results(response) shouldContainExactly listOf("CREATED")
                countRows("APPROVED") shouldBe 2L
                jdbcTemplate.queryForList<String>(
                    "SELECT r.source_txn_id FROM first_sale_notification n JOIN revenue r ON r.id = n.revenue_id",
                ) shouldContainExactly listOf("80004")
            }
        }

        `when`("이미 알린 사업장과 아직 알리지 않은 사업장의 승인이 한 요청에 섞여 오면") {
            clearTransactionalTables()
            post(array(record(1001, "SHINHAN", "80006")))
            post(array(record(1001, "KB", "80007"), record(1002, "KB", "80008")))

            then("아직 알리지 않은 사업장에만 대기 행을 만든다") {
                notifiedSourceTxnIds() shouldContainExactly listOf("80006", "80008")
            }
        }

        `when`("검증에 실패한 레코드가 오면") {
            val before = counter("revenue.ingest.records", "revenue_type", "UNKNOWN", "result", "invalid")
            post(array(record(1001, "SHINHAN", "80006", status = "PENDING")))

            then("지표에서는 revenue_type을 UNKNOWN으로 센다") {
                counter("revenue.ingest.records", "revenue_type", "UNKNOWN", "result", "invalid") shouldBe before + 1.0
            }
        }

        `when`("잠금 충돌이 한 번 나면") {
            clearTransactionalTables()
            val retriesBefore = counter("revenue.ingest.retries")
            val response = withInjectedDeadlocks(failures = 1) { post(array(record(1001, "SHINHAN", "80007"))) }

            then("요청 트랜잭션을 다시 실행해 한 번만 저장하고 재시도를 한 번 센다") {
                response.statusCode() shouldBe 200
                results(response) shouldContainExactly listOf("CREATED")
                countRows("APPROVED") shouldBe 1L
                count("first_sale_notification") shouldBe 1L
                counter("revenue.ingest.retries") shouldBe retriesBefore + 1.0
            }
        }

        `when`("잠금 충돌이 계속 나면") {
            clearTransactionalTables()
            val retriesBefore = counter("revenue.ingest.retries")
            val response = withInjectedDeadlocks(failures = 100) { post(array(record(1001, "SHINHAN", "80008"))) }

            then("세 번 시도한 뒤 503으로 응답하고 아무것도 저장하지 않는다") {
                response.statusCode() shouldBe 503
                mapper.readTree(response.body())["detail"].stringValue() shouldContain "같은 요청을 다시 보내 주세요"
                countRows("APPROVED") shouldBe 0L
                count("first_sale_notification") shouldBe 0L
                counter("revenue.ingest.retries") shouldBe retriesBefore + 3.0
            }
        }

        `when`("후보가 아닌 승인과 후보 승인을 함께 저장하다 알림 대기 행에서 잠금 충돌이 한 번 나면") {
            clearTransactionalTables()
            val skippedBefore = counter("first.sale.notifications.skipped", "reason", "not_today")
            // 첫 시도는 후보를 가린 뒤 알림 대기 행 INSERT에서 실패하고, 다시 실행한 시도가 커밋된다.
            val response = withInjectedDeadlocks(failures = 1, table = "first_sale_notification") {
                post(array(record(2011, "SHINHAN", "80021", businessDate = "2026-11-26"), record(2012, "SHINHAN", "80022")))
            }

            then("버려진 첫 시도는 세지 않고 커밋된 승인만 한 번 센다") {
                response.statusCode() shouldBe 200
                counter("first.sale.notifications.skipped", "reason", "not_today") shouldBe skippedBefore + 1.0
            }
        }

        `when`("매출은 들어갔는데 같은 요청의 알림 대기 행 저장에서 잠금 충돌이 계속 나면") {
            clearTransactionalTables()
            val response = withInjectedDeadlocks(failures = 100, table = "first_sale_notification") {
                post(array(record(1001, "SHINHAN", "80009"), record(1001, "SHINHAN", "80010", status = "CANCELED")))
            }

            then("요청 전체가 트랜잭션 하나이므로 먼저 넣은 승인과 취소도 롤백된다") {
                response.statusCode() shouldBe 503
                countRows("APPROVED") shouldBe 0L
                countRows("CANCELED") shouldBe 0L
                count("first_sale_notification") shouldBe 0L
            }
        }

        `when`("여러 스레드가 겹치는 레코드를 서로 다른 순서로 동시에 보내면") {
            clearTransactionalTables()
            // INSERT 한 문장은 금방 끝나서 요청끼리 실제로 겹치지 않을 수 있다.
            // 이 시나리오에서만 행마다 2ms를 쉬는 트리거를 걸어, 키를 잡는 순서가 다르면 반드시 데드락이 나게 한다.
            jdbcTemplate.execute(
                """
                CREATE OR REPLACE FUNCTION test_slow_insert() RETURNS trigger AS $$
                BEGIN PERFORM pg_sleep(0.002); RETURN NEW; END
                $$ LANGUAGE plpgsql
                """.trimIndent(),
            )
            jdbcTemplate.execute("CREATE TRIGGER test_slow_insert BEFORE INSERT ON revenue FOR EACH ROW EXECUTE FUNCTION test_slow_insert()")
            val records = (1..200).map { record(3000L + it % 10, "SHINHAN", "C$it") }
            val retriesBefore = counter("revenue.ingest.retries")
            val responses = try {
                runConcurrently(threads = 8) { thread ->
                    val ordered = if (thread % 2 == 0) records else records.reversed()
                    val rotated = ordered.drop(thread * 25) + ordered.take(thread * 25)
                    post(array(*rotated.toTypedArray()))
                }
            } finally {
                jdbcTemplate.execute("DROP TRIGGER IF EXISTS test_slow_insert ON revenue")
                jdbcTemplate.execute("DROP FUNCTION IF EXISTS test_slow_insert()")
            }

            then("모든 요청이 성공하고 각 레코드와 사업장·영업일별 알림 대기 행이 한 번씩만 생긴다") {
                responses.map { it.statusCode() }.toSet() shouldContainOnly setOf(200)
                responses.sumOf { summary(it)["created"].intValue() } shouldBe 200
                countRows("APPROVED") shouldBe 200L
                count("first_sale_notification") shouldBe 10L
            }

            then("키 순서를 고정했으므로 데드락으로 인한 재시도가 한 번도 일어나지 않는다") {
                counter("revenue.ingest.retries") shouldBe retriesBefore
            }
        }
    }
})
