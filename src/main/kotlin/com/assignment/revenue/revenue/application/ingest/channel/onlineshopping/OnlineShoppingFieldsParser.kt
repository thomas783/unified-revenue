package com.assignment.revenue.revenue.application.ingest.channel.onlineshopping

import com.assignment.revenue.revenue.application.ingest.channel.ChannelFieldsParser
import com.assignment.revenue.revenue.application.ingest.channel.ChannelFieldsResult
import com.assignment.revenue.revenue.domain.ChannelDetail
import com.assignment.revenue.revenue.domain.RevenueType
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode

/** 온라인쇼핑 채널 필드. product_type을 읽고, 네이버 배송비 라인인지 판단한다(docs/SPEC_DECISIONS.md S-11). */
@Component
class OnlineShoppingFieldsParser : ChannelFieldsParser {
    override val revenueType = RevenueType.ONLINE_SHOPPING

    override fun parse(node: JsonNode): ChannelFieldsResult {
        val productTypeNode = node.get(PRODUCT_TYPE)
        if (productTypeNode != null && !productTypeNode.isNull && !productTypeNode.isString) {
            return ChannelFieldsResult.Invalid("product_type은 문자열이어야 합니다.")
        }
        val productType = productTypeNode?.takeIf { it.isString }?.stringValue()
        val source = node.get(SOURCE)?.takeIf { it.isString }?.stringValue()
        return ChannelFieldsResult.Valid(
            ChannelDetail.OnlineShopping(
                productType = productType,
                shippingLine = source == NAVER_SMARTSTORE && productType == SHIPPING_PRODUCT_TYPE,
            ),
        )
    }

    private companion object {
        const val SOURCE = "source"
        const val PRODUCT_TYPE = "product_type"

        // 네이버 스마트스토어는 배송비를 product_type이 DELIVERY인 별도 라인으로 보낸다(과제 정의서 §2.5 샘플, docs/SAMPLE_DATA.md).
        const val NAVER_SMARTSTORE = "NAVER_SMARTSTORE"
        const val SHIPPING_PRODUCT_TYPE = "DELIVERY"
    }
}
