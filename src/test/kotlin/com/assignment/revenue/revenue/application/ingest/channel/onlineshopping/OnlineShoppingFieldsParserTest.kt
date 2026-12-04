package com.assignment.revenue.revenue.application.ingest.channel.onlineshopping

import com.assignment.revenue.revenue.application.ingest.dto.ChannelFieldsResult
import com.assignment.revenue.revenue.domain.ChannelDetail
import com.assignment.revenue.revenue.domain.RevenueType
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import tools.jackson.databind.json.JsonMapper

class OnlineShoppingFieldsParserTest : DescribeSpec({

    val mapper = JsonMapper.builder().build()
    val parser = OnlineShoppingFieldsParser()

    fun parse(json: String) = parser.parse(mapper.readTree(json))

    describe("revenueType") {

        it("온라인쇼핑을 맡는다") {
            parser.revenueType shouldBe RevenueType.ONLINE_SHOPPING
        }
    }

    describe("parse") {

        it("네이버의 product_type DELIVERY 라인은 배송비 라인이다") {
            parse("""{"source": "NAVER_SMARTSTORE", "product_type": "DELIVERY"}""") shouldBe
                ChannelFieldsResult.Valid(ChannelDetail.OnlineShopping("DELIVERY", shippingLine = true))
        }

        it("네이버의 상품 라인은 배송비 라인이 아니다") {
            parse("""{"source": "NAVER_SMARTSTORE", "product_type": "PROD_ORDER"}""") shouldBe
                ChannelFieldsResult.Valid(ChannelDetail.OnlineShopping("PROD_ORDER", shippingLine = false))
        }

        it("네이버가 아닌 source는 product_type이 DELIVERY여도 배송비 라인으로 보지 않는다") {
            parse("""{"source": "OTHER_MALL", "product_type": "DELIVERY"}""") shouldBe
                ChannelFieldsResult.Valid(ChannelDetail.OnlineShopping("DELIVERY", shippingLine = false))
        }

        it("product_type이 없거나 null이면 null로 읽는다") {
            parse("""{"source": "NAVER_SMARTSTORE"}""") shouldBe
                ChannelFieldsResult.Valid(ChannelDetail.OnlineShopping(null, shippingLine = false))
            parse("""{"source": "NAVER_SMARTSTORE", "product_type": null}""") shouldBe
                ChannelFieldsResult.Valid(ChannelDetail.OnlineShopping(null, shippingLine = false))
        }

        it("source가 없거나 문자열이 아니면 배송비 라인으로 보지 않는다") {
            parse("""{"product_type": "DELIVERY"}""") shouldBe
                ChannelFieldsResult.Valid(ChannelDetail.OnlineShopping("DELIVERY", shippingLine = false))
            parse("""{"source": 1, "product_type": "DELIVERY"}""") shouldBe
                ChannelFieldsResult.Valid(ChannelDetail.OnlineShopping("DELIVERY", shippingLine = false))
        }

        it("product_type이 문자열이 아니면 Invalid다") {
            parse("""{"source": "NAVER_SMARTSTORE", "product_type": 1}""") shouldBe
                ChannelFieldsResult.Invalid("product_type은 문자열이어야 합니다.")
        }
    }
})
