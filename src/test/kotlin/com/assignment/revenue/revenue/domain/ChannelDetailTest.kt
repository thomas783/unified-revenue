package com.assignment.revenue.revenue.domain

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe

class ChannelDetailTest : DescribeSpec({

    describe("revenueType") {

        it("상세 타입마다 revenue_type이 하나로 정해진다") {
            ChannelDetail.Card.revenueType shouldBe RevenueType.CARD
            ChannelDetail.DeliveryApp.revenueType shouldBe RevenueType.DELIVERY_APP
            ChannelDetail.OnlineShopping(null, shippingLine = false).revenueType shouldBe RevenueType.ONLINE_SHOPPING
        }
    }

    describe("firstSaleEligible") {

        it("카드와 배달앱은 언제나 첫 매출 알림 대상이 될 수 있다") {
            ChannelDetail.Card.firstSaleEligible.shouldBeTrue()
            ChannelDetail.DeliveryApp.firstSaleEligible.shouldBeTrue()
        }

        it("온라인쇼핑은 배송비 라인이 아닐 때만 대상이다") {
            ChannelDetail.OnlineShopping("PROD_ORDER", shippingLine = false).firstSaleEligible.shouldBeTrue()
            ChannelDetail.OnlineShopping("DELIVERY", shippingLine = true).firstSaleEligible.shouldBeFalse()
        }
    }
})
