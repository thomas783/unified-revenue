package com.assignment.revenue.notification.domain

import com.assignment.revenue.support.revenueRecord
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe

class FirstSaleNotificationPayloadTest : DescribeSpec({

    describe("of") {

        it("과제 예시와 같은 문구 재료를 만든다") {
            val payload = FirstSaleNotificationPayload.of(revenueRecord(source = "SHINHAN", transactedAt = "2026-11-27T09:14:05+09:00"), "맛집식당")

            payload shouldBe FirstSaleNotificationPayload("맛집식당", "09:14", "신한카드", 15000)
        }

        it("다른 오프셋으로 온 시각도 Asia/Seoul 기준 HH:mm으로 바꾼다") {
            val payload = FirstSaleNotificationPayload.of(revenueRecord(source = "SHINHAN", transactedAt = "2026-11-27T00:14:59Z"), "맛집식당")

            payload.transactedTime shouldBe "09:14"
        }
    }

    describe("toMessage") {

        it("제목 줄과 본문 줄을 과제 템플릿대로 만들고 금액에 천 단위 쉼표를 붙인다") {
            FirstSaleNotificationPayload("맛집식당", "09:14", "신한카드", 15000).toMessage() shouldBe
                "오늘 첫 매출이 확인됐어요\n맛집식당 사장님, 09:14 신한카드에서 15,000원 매출이 발생했어요. 오늘도 힘내세요!"
            FirstSaleNotificationPayload("사업장 2002", "00:00", "네이버 스마트스토어", 1234567).toMessage().lines()[1] shouldBe
                "사업장 2002 사장님, 00:00 네이버 스마트스토어에서 1,234,567원 매출이 발생했어요. 오늘도 힘내세요!"
        }
    }

    describe("fallbackBusinessName") {

        it("사업장 테이블에 없는 사업장은 대체 문구를 쓴다") {
            FirstSaleNotificationPayload.fallbackBusinessName(2002) shouldBe "사업장 2002"
        }
    }
})
