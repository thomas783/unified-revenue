package com.assignment.revenue.revenue.application.ingest.channel.card

import com.assignment.revenue.revenue.application.ingest.channel.ChannelFieldsResult
import com.assignment.revenue.revenue.domain.ChannelDetail
import com.assignment.revenue.revenue.domain.RevenueType
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import tools.jackson.databind.json.JsonMapper

class CardFieldsParserTest : DescribeSpec({

    val parser = CardFieldsParser()

    it("카드를 맡고, 해석하는 채널 필드가 없으므로 언제나 카드 상세를 만든다") {
        parser.revenueType shouldBe RevenueType.CARD
        parser.parse(JsonMapper.builder().build().readTree("""{"card_status": 1, "product_type": 2}""")) shouldBe
            ChannelFieldsResult.Valid(ChannelDetail.Card)
    }
})
