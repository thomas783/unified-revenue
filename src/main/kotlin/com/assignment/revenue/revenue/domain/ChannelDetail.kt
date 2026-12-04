package com.assignment.revenue.revenue.domain

/**
 * revenue_type별로 시스템이 해석하는 채널 필드(docs/DESIGN_DECISIONS.md D-05 V2).
 * 해석하지 않는 채널 필드는 RevenueRecord.payload 원문에만 남는다.
 */
sealed interface ChannelDetail {
    val revenueType: RevenueType

    /** 첫 매출 알림 대상이 될 수 있는 매출인지. 금액, 영업일, 취소 여부는 알림 쪽(FirstSaleNotificationEnqueuer와 알림 대기 행 INSERT)이 따로 본다. */
    val firstSaleEligible: Boolean

    /** 카드. 해석하는 채널 필드가 아직 없다. card_number는 revenue_type과 상관없이 파서가 지운다(docs/DESIGN_DECISIONS.md D-10). */
    data object Card : ChannelDetail {
        override val revenueType = RevenueType.CARD
        override val firstSaleEligible = true
    }

    /** 배달앱. 해석하는 채널 필드가 아직 없다. */
    data object DeliveryApp : ChannelDetail {
        override val revenueType = RevenueType.DELIVERY_APP
        override val firstSaleEligible = true
    }

    /**
     * 온라인쇼핑. 배송비 라인인지(shippingLine)는 온라인쇼핑 전략이 판단한다.
     * 배송비 라인은 저장하지만 첫 매출 알림 대상에서는 뺀다(docs/SPEC_DECISIONS.md S-11).
     */
    data class OnlineShopping(val productType: String?, val shippingLine: Boolean) : ChannelDetail {
        override val revenueType: RevenueType get() = RevenueType.ONLINE_SHOPPING
        override val firstSaleEligible: Boolean get() = !shippingLine
    }
}
