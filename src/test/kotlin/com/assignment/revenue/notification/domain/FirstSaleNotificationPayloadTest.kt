package com.assignment.revenue.notification.domain

import com.assignment.revenue.ingest.domain.ChannelDetail
import com.assignment.revenue.ingest.domain.RecordStatus
import com.assignment.revenue.ingest.domain.RevenueRecord
import com.assignment.revenue.ingest.domain.RevenueType
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotContainDuplicates
import io.kotest.matchers.shouldBe
import tools.jackson.databind.json.JsonMapper
import java.time.LocalDate
import java.time.OffsetDateTime

class FirstSaleNotificationPayloadTest : DescribeSpec({

    fun record(source: String, transactedAt: String) = RevenueRecord(
        index = 0,
        businessId = 1001,
        source = source,
        sourceTxnId = "50001",
        status = RecordStatus.APPROVED,
        amount = 15000,
        transactedAt = OffsetDateTime.parse(transactedAt),
        businessDate = LocalDate.parse("2026-11-27"),
        payload = JsonMapper.builder().build().createObjectNode(),
        detail = ChannelDetail.Card,
    )

    describe("of") {

        it("과제 예시와 같은 문구 재료를 만든다") {
            val payload = FirstSaleNotificationPayload.of(record("SHINHAN", "2026-11-27T09:14:05+09:00"), "맛집식당")

            payload shouldBe FirstSaleNotificationPayload("맛집식당", "09:14", "신한카드", 15000)
        }

        it("다른 오프셋으로 온 시각도 Asia/Seoul 기준 HH:mm으로 바꾼다") {
            val payload = FirstSaleNotificationPayload.of(record("SHINHAN", "2026-11-27T00:14:59Z"), "맛집식당")

            payload.transactedTime shouldBe "09:14"
        }
    }

    describe("ChannelName") {

        it("알려진 source는 표시 이름으로 바꾼다") {
            ChannelName.of("KB") shouldBe "KB국민카드"
            ChannelName.of("NAVER_SMARTSTORE") shouldBe "네이버 스마트스토어"
        }

        it("모르는 source는 코드를 그대로 보여 준다") {
            ChannelName.of("NEW_CHANNEL") shouldBe "NEW_CHANNEL"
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

    describe("fallbackBusinessName") {

        it("사업장 테이블에 없는 사업장은 대체 문구를 쓴다") {
            FirstSaleNotificationPayload.fallbackBusinessName(2002) shouldBe "사업장 2002"
        }
    }
})
