package com.assignment.revenue.notification.domain

import com.assignment.revenue.revenue.domain.RevenueType

/**
 * source별 채널 표시 이름(docs/SPEC_DECISIONS.md S-14). 알려진 source를 revenue_type별 enum으로 묶는다.
 * 매핑이 없는 source는 코드를 그대로 보여 준다. KB, HYUNDAI, BC의 이름은 문서에 없어 가정한 이름이다.
 * enum은 클래스를 상속할 수 없으므로 부모를 sealed interface로 둔다.
 */
sealed interface ChannelName {
    /** source 코드. enum 상수 이름과 같다. */
    val name: String
    val displayName: String
    val revenueType: RevenueType

    enum class Card(override val displayName: String) : ChannelName {
        SHINHAN("신한카드"),
        KB("KB국민카드"),
        HYUNDAI("현대카드"),
        BC("BC카드"),
        ;

        override val revenueType: RevenueType get() = RevenueType.CARD
    }

    enum class DeliveryApp(override val displayName: String) : ChannelName {
        BAEMIN("배달의민족"),
        COUPANG_EATS("쿠팡이츠"),
        YOGIYO("요기요"),
        ;

        override val revenueType: RevenueType get() = RevenueType.DELIVERY_APP
    }

    enum class OnlineShopping(override val displayName: String) : ChannelName {
        NAVER_SMARTSTORE("네이버 스마트스토어"),
        ;

        override val revenueType: RevenueType get() = RevenueType.ONLINE_SHOPPING
    }

    companion object {
        /** 모든 그룹의 상수. 그룹을 추가하면 여기에도 넣는다(빠지면 테스트가 실패한다). */
        val entries: List<ChannelName> = Card.entries + DeliveryApp.entries + OnlineShopping.entries

        private val bySource: Map<String, ChannelName> = entries.associateBy { it.name }

        /** source에 대응하는 표시 이름. 표에 없는 source는 받은 값을 그대로 쓴다(docs/SPEC_DECISIONS.md S-14). */
        fun displayNameOf(source: String): String = bySource[source]?.displayName ?: source
    }
}
