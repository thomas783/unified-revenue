package com.assignment.revenue.revenue.application.ingest.channel.deliveryapp

import com.assignment.revenue.revenue.application.ingest.channel.ChannelFieldsResult
import com.assignment.revenue.revenue.domain.ChannelDetail
import com.assignment.revenue.revenue.domain.RevenueType
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import tools.jackson.databind.json.JsonMapper

class DeliveryAppFieldsParserTest : DescribeSpec({

    val parser = DeliveryAppFieldsParser()

    it("배달앱을 맡고, 해석하는 채널 필드가 없으므로 언제나 배달앱 상세를 만든다") {
        parser.revenueType shouldBe RevenueType.DELIVERY_APP
        parser.parse(JsonMapper.builder().build().readTree("""{"service_type": "BAERA", "delivery_tip": "x"}""")) shouldBe
            ChannelFieldsResult.Valid(ChannelDetail.DeliveryApp)
    }
})
