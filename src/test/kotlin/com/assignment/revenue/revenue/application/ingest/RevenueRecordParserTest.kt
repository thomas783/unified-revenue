package com.assignment.revenue.revenue.application.ingest

import com.assignment.revenue.revenue.application.ingest.channel.card.CardFieldsParser
import com.assignment.revenue.revenue.application.ingest.channel.deliveryapp.DeliveryAppFieldsParser
import com.assignment.revenue.revenue.application.ingest.channel.onlineshopping.OnlineShoppingFieldsParser
import com.assignment.revenue.revenue.application.ingest.dto.ParseResult
import com.assignment.revenue.revenue.domain.ChannelDetail
import com.assignment.revenue.revenue.domain.RecordKey
import com.assignment.revenue.revenue.domain.RecordStatus
import com.assignment.revenue.revenue.domain.RevenueType
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import java.time.LocalDate
import java.time.OffsetDateTime

class RevenueRecordParserTest : DescribeSpec({

    val mapper = JsonMapper.builder().build()
    val strategies = listOf(CardFieldsParser(), DeliveryAppFieldsParser(), OnlineShoppingFieldsParser())
    val parser = RevenueRecordParser(strategies)

    fun fixture(name: String): List<JsonNode> {
        val text = checkNotNull(javaClass.getResource("/fixtures/sample/$name")).readText()
        return mapper.readTree(text).values().toList()
    }

    fun cardRecord(): ObjectNode = fixture("2-1-card.json").first().deepCopy() as ObjectNode

    describe("생성") {

        it("전략이 빠진 revenue_type이 있으면 만들 수 없다") {
            val error = shouldThrow<IllegalStateException> {
                RevenueRecordParser(listOf(CardFieldsParser(), DeliveryAppFieldsParser()))
            }
            error.message shouldContain "없음: [ONLINE_SHOPPING]"
        }

        it("같은 revenue_type의 전략이 둘이면 만들 수 없다") {
            val error = shouldThrow<IllegalStateException> { RevenueRecordParser(strategies + CardFieldsParser()) }
            error.message shouldContain "중복: [CARD]"
        }
    }

    describe("parse") {

        it("샘플 카드 레코드를 공통 필드로 읽고 원문에서 card_number를 뺀다") {
            val result = parser.parse(0, cardRecord())

            val record = result.shouldBeInstanceOf<ParseResult.Valid>().record
            record.businessId shouldBe 1001L
            record.revenueType shouldBe RevenueType.CARD
            record.detail shouldBe ChannelDetail.Card
            record.key shouldBe RecordKey("SHINHAN", "50001")
            record.status shouldBe RecordStatus.APPROVED
            record.amount shouldBe 15000L
            record.transactedAt shouldBe OffsetDateTime.parse("2026-11-27T09:14:05+09:00")
            record.businessDate shouldBe LocalDate.parse("2026-11-27")
            record.payload.has("card_number").shouldBeFalse()
            record.payload["authorization_number"].stringValue() shouldBe "30012345"
        }

        it("샘플 14건은 모두 검증을 통과하고 revenue_type에 맞는 채널 상세를 만든다") {
            val all = listOf(
                "2-1-card.json", "2-2-baemin.json", "2-3-coupang-eats.json", "2-4-yogiyo.json", "2-5-naver-smartstore.json",
            ).flatMap(::fixture)

            all.size shouldBe 14
            all.forEachIndexed { index, node ->
                withClue("index $index") {
                    val record = parser.parse(index, node).shouldBeInstanceOf<ParseResult.Valid>().record
                    record.revenueType.name shouldBe node["revenue_type"].stringValue()
                }
            }
        }

        it("네이버 상품 라인은 첫 매출 알림 대상이다") {
            val product = fixture("2-5-naver-smartstore.json")[0]

            val record = parser.parse(0, product).shouldBeInstanceOf<ParseResult.Valid>().record
            record.detail shouldBe ChannelDetail.OnlineShopping(productType = "PROD_ORDER", shippingLine = false)
            record.detail.firstSaleEligible.shouldBeTrue()
        }

        it("네이버 배송비 라인은 온라인쇼핑 전략이 가려 첫 매출 알림 대상에서 뺀다") {
            val shipping = fixture("2-5-naver-smartstore.json")[1]

            val record = parser.parse(1, shipping).shouldBeInstanceOf<ParseResult.Valid>().record
            record.detail shouldBe ChannelDetail.OnlineShopping(productType = "DELIVERY", shippingLine = true)
            record.detail.firstSaleEligible.shouldBeFalse()
        }

        it("온라인쇼핑 레코드의 product_type이 문자열이 아니면 INVALID다") {
            val node = (fixture("2-5-naver-smartstore.json")[0].deepCopy() as ObjectNode).put("product_type", 1)

            parser.parse(0, node).shouldBeInstanceOf<ParseResult.Invalid>().reason shouldContain "product_type"
        }

        it("카드 레코드의 product_type은 해석하지 않으므로 검사하지 않고 원문에 남긴다") {
            val node = cardRecord().put("product_type", 1)

            val record = parser.parse(0, node).shouldBeInstanceOf<ParseResult.Valid>().record
            record.detail shouldBe ChannelDetail.Card
            record.payload["product_type"].intValue() shouldBe 1
        }

        it("카드가 아닌 레코드에 섞여 온 card_number도 원문에서 뺀다") {
            val node = (fixture("2-2-baemin.json").first().deepCopy() as ObjectNode)
                .put("card_number", "1111-22**-****-3333")

            val record = parser.parse(0, node).shouldBeInstanceOf<ParseResult.Valid>().record
            record.revenueType shouldBe RevenueType.DELIVERY_APP
            record.payload.has("card_number").shouldBeFalse()
        }

        it("source와 source_txn_id의 길이는 PostgreSQL처럼 코드 포인트로 센다") {
            val emoji = "\uD83D\uDE00"

            parser.parse(0, cardRecord().put("source", emoji.repeat(30))).shouldBeInstanceOf<ParseResult.Valid>()
            parser.parse(0, cardRecord().put("source", emoji.repeat(31)))
                .shouldBeInstanceOf<ParseResult.Invalid>().reason shouldBe "source는 30자 이하여야 합니다."
            parser.parse(0, cardRecord().put("source_txn_id", "X".repeat(101)))
                .shouldBeInstanceOf<ParseResult.Invalid>().reason shouldBe "source_txn_id는 100자 이하여야 합니다."
        }

        it("4자리 연도가 아닌 날짜와 시각은 INVALID다") {
            listOf("+10000-01-01", "0000-01-01", "-0001-01-01").forEach { date ->
                withClue(date) {
                    parser.parse(0, cardRecord().put("business_date", date))
                        .shouldBeInstanceOf<ParseResult.Invalid>().reason shouldContain "business_date"
                }
            }
            parser.parse(0, cardRecord().put("transacted_at", "+10000-01-01T00:00:00+09:00"))
                .shouldBeInstanceOf<ParseResult.Invalid>().reason shouldContain "transacted_at"
        }

        it("중첩된 객체와 배열 안의 문자열도 저장할 수 있는지 검사한다") {
            val node = cardRecord()
            node.putArray("items").addObject().put("name", "a\u0000b")

            parser.parse(0, node).shouldBeInstanceOf<ParseResult.Invalid>().reason shouldStartWith "items 값에"
        }

        it("필드 이름에 저장할 수 없는 문자가 있으면 그 이름을 쓰지 않고 알린다") {
            parser.parse(0, cardRecord().put("k\u0000", 1))
                .shouldBeInstanceOf<ParseResult.Invalid>().reason shouldStartWith "필드 이름에"
        }

        it("짝 없는 서로게이트가 든 source_txn_id는 INVALID이고 응답에 돌려주지 않는다") {
            val invalid = parser.parse(0, cardRecord().put("source_txn_id", "50001\uD800"))
                .shouldBeInstanceOf<ParseResult.Invalid>()

            invalid.reason shouldStartWith "source_txn_id 값에"
            invalid.source shouldBe "SHINHAN"
            invalid.sourceTxnId shouldBe null
        }

        it("저장하지 않는 card_number에 든 문자는 검사하지 않는다") {
            parser.parse(0, cardRecord().put("card_number", "1111\u0000")).shouldBeInstanceOf<ParseResult.Valid>()
        }

        it("status가 APPROVED나 CANCELED가 아니면 그 레코드만 INVALID다") {
            val node = cardRecord().put("status", "PENDING")

            val invalid = parser.parse(3, node).shouldBeInstanceOf<ParseResult.Invalid>()
            invalid.index shouldBe 3
            invalid.sourceTxnId shouldBe "50001"
            invalid.reason shouldContain "status"
        }

        it("필수 공통 필드가 없으면 INVALID다") {
            val node = cardRecord().apply { remove("business_date") }

            parser.parse(0, node).shouldBeInstanceOf<ParseResult.Invalid>().reason shouldContain "business_date"
        }

        it("오프셋이 없는 거래 시각은 INVALID다") {
            val node = cardRecord().put("transacted_at", "2026-11-27T09:14:05")

            parser.parse(0, node).shouldBeInstanceOf<ParseResult.Invalid>().reason shouldContain "transacted_at"
        }

        it("문자열로 온 금액은 INVALID다") {
            val node = cardRecord().put("amount", "15000")

            parser.parse(0, node).shouldBeInstanceOf<ParseResult.Invalid>().reason shouldContain "amount"
        }

        it("JSON 객체가 아닌 원소는 식별자 없이 INVALID다") {
            listOf("\"text\"", "[]", "1", "null").forEach { json ->
                withClue(json) {
                    parser.parse(3, mapper.readTree(json)) shouldBe ParseResult.Invalid(3, null, null, "레코드는 JSON 객체여야 합니다.")
                }
            }
        }

        it("INVALID 응답의 source_txn_id는 없으면 null이고, source는 그대로 돌려준다") {
            val invalid = parser.parse(0, cardRecord().apply { remove("source_txn_id") }).shouldBeInstanceOf<ParseResult.Invalid>()

            invalid.source shouldBe "SHINHAN"
            invalid.sourceTxnId shouldBe null
        }

        it("INVALID 응답의 source는 없거나 저장할 수 없으면 null이고, source_txn_id는 그대로 돌려준다") {
            val sourceTxnId = cardRecord()["source_txn_id"].stringValue()
            val missing = parser.parse(0, cardRecord().apply { remove("source") }).shouldBeInstanceOf<ParseResult.Invalid>()
            val unstorable = parser.parse(0, cardRecord().put("source", "SHIN\u0000HAN")).shouldBeInstanceOf<ParseResult.Invalid>()

            missing.source shouldBe null
            missing.sourceTxnId shouldBe sourceTxnId
            unstorable.reason shouldStartWith "source 값에"
            unstorable.source shouldBe null
            unstorable.sourceTxnId shouldBe sourceTxnId
        }

        it("형식 문제와 저장 제약 위반이 함께 있으면 형식 문제를 먼저 알린다(docs/API.md)") {
            val node = cardRecord().put("source", "S".repeat(31)).apply { remove("amount") }

            parser.parse(0, node).shouldBeInstanceOf<ParseResult.Invalid>().reason shouldBe "amount는 정수여야 합니다."
        }
    }
})
