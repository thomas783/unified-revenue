package com.assignment.revenue.revenue.application.ingest.channel.deliveryapp

import com.assignment.revenue.revenue.application.ingest.channel.ChannelFieldsParser
import com.assignment.revenue.revenue.application.ingest.channel.ChannelFieldsResult
import com.assignment.revenue.revenue.domain.ChannelDetail
import com.assignment.revenue.revenue.domain.RevenueType
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode

/** 배달앱 채널 필드. 해석하는 필드가 아직 없다. */
@Component
class DeliveryAppFieldsParser : ChannelFieldsParser {
    override val revenueType = RevenueType.DELIVERY_APP

    override fun parse(node: JsonNode): ChannelFieldsResult = ChannelFieldsResult.Valid(ChannelDetail.DeliveryApp)
}
