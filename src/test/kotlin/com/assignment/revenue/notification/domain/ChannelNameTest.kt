package com.assignment.revenue.notification.domain

import com.assignment.revenue.revenue.domain.RevenueType
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotContainDuplicates
import io.kotest.matchers.shouldBe

class ChannelNameTest : DescribeSpec({

    describe("ChannelName") {

        it("알려진 source는 표시 이름으로 바꾼다") {
            ChannelName.displayNameOf("KB") shouldBe "KB국민카드"
            ChannelName.displayNameOf("NAVER_SMARTSTORE") shouldBe "네이버 스마트스토어"
        }

        it("모르는 source는 코드를 그대로 보여 준다") {
            ChannelName.displayNameOf("NEW_CHANNEL") shouldBe "NEW_CHANNEL"
        }

        it("source는 revenue_type별 그룹에 속한다") {
            ChannelName.Card.SHINHAN.revenueType shouldBe RevenueType.CARD
            ChannelName.DeliveryApp.BAEMIN.revenueType shouldBe RevenueType.DELIVERY_APP
            ChannelName.OnlineShopping.NAVER_SMARTSTORE.revenueType shouldBe RevenueType.ONLINE_SHOPPING
        }

        it("모든 그룹의 상수가 조회 목록에 들어 있다") {
            val declared = ChannelName::class.sealedSubclasses.flatMap { it.java.enumConstants.toList() }

            ChannelName.entries shouldContainExactlyInAnyOrder declared
        }

        it("source 코드는 그룹을 통틀어 겹치지 않는다") {
            ChannelName.entries.map { it.name }.shouldNotContainDuplicates()
        }
    }
})
