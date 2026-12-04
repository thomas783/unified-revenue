package com.assignment.revenue.notification.application

import com.assignment.revenue.notification.domain.FirstSaleNotificationPayload
import com.assignment.revenue.revenue.domain.ChannelDetail
import com.assignment.revenue.support.TestcontainersConfiguration
import com.assignment.revenue.support.revenueRecord
import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import

@SpringBootTest
@Import(TestcontainersConfiguration::class)
@ApplyExtension(SpringExtension::class)
class FirstSaleNotificationPayloadFactoryTest(
    private val firstSaleNotificationPayloadFactory: FirstSaleNotificationPayloadFactory,
) : BehaviorSpec({

    given("샘플 사업장(1001 맛집식당, 1002 동네분식)이 사업장 테이블에 있을 때") {

        `when`("등록된 사업장과 없는 사업장의 레코드로 문구 재료를 만들면") {
            val card = revenueRecord(sourceTxnId = "P1", businessId = 1001)
            val delivery = revenueRecord(
                source = "BAEMIN",
                sourceTxnId = "P2",
                businessId = 1002,
                transactedAt = "2026-11-27T00:14:59Z",
                detail = ChannelDetail.DeliveryApp,
            )
            val unknown = revenueRecord(sourceTxnId = "P3", businessId = 2002)
            val payloads = firstSaleNotificationPayloadFactory.create(listOf(card, delivery, unknown))

            then("상호명은 사업장 테이블에서 읽는다") {
                payloads.getValue(card) shouldBe FirstSaleNotificationPayload("맛집식당", "09:14", "신한카드", 15000)
                payloads.getValue(delivery) shouldBe FirstSaleNotificationPayload("동네분식", "09:14", "배달의민족", 15000)
            }

            then("사업장 테이블에 없는 사업장은 대체 문구를 쓴다") {
                payloads.getValue(unknown).businessName shouldBe "사업장 2002"
            }
        }

        `when`("빈 목록을 넘기면") {
            then("빈 결과를 돌려준다") {
                firstSaleNotificationPayloadFactory.create(emptyList()) shouldBe emptyMap()
            }
        }
    }
})
