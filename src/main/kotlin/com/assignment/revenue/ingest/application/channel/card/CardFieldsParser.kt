package com.assignment.revenue.ingest.application.channel.card

import com.assignment.revenue.ingest.application.channel.ChannelFieldsParser
import com.assignment.revenue.ingest.application.channel.ChannelFieldsResult
import com.assignment.revenue.record.domain.ChannelDetail
import com.assignment.revenue.record.domain.RevenueType
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode

/** 카드 채널 필드. 해석하는 필드가 아직 없다. card_number 제거는 RevenueRecordParser가 공통으로 한다(docs/DESIGN_DECISIONS.md D-10). */
@Component
class CardFieldsParser : ChannelFieldsParser {
    override val revenueType = RevenueType.CARD

    override fun parse(node: JsonNode): ChannelFieldsResult = ChannelFieldsResult.Valid(ChannelDetail.Card)
}
