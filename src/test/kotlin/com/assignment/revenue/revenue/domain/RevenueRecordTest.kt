package com.assignment.revenue.revenue.domain

import com.assignment.revenue.support.revenueRecord
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

class RevenueRecordTest : DescribeSpec({

    describe("revenueType") {

        it("채널 상세에서 정해진다") {
            revenueRecord(detail = ChannelDetail.Card).revenueType shouldBe RevenueType.CARD
            revenueRecord(detail = ChannelDetail.DeliveryApp).revenueType shouldBe RevenueType.DELIVERY_APP
            revenueRecord(detail = ChannelDetail.OnlineShopping("PROD_ORDER", shippingLine = false)).revenueType shouldBe
                RevenueType.ONLINE_SHOPPING
        }
    }

    describe("key") {

        it("source와 source_txn_id로 만든다") {
            revenueRecord(source = "KB", sourceTxnId = "50002").key shouldBe RecordKey("KB", "50002")
        }
    }

    describe("toString") {

        it("식별자만 보여 주고 원문 값은 로그에 남지 않게 한다") {
            val text = revenueRecord(extra = mapOf("authorization_number" to "30012345", "merchant_number" to "M-778899")).toString()

            text shouldContain "sourceTxnId=50001"
            text shouldNotContain "30012345"
            text shouldNotContain "M-778899"
            text shouldNotContain "15000"
        }
    }
})
