package com.assignment.revenue.notification.application

import com.assignment.revenue.business.BusinessRepository
import com.assignment.revenue.notification.domain.FirstSaleNotificationPayload
import com.assignment.revenue.revenue.domain.RevenueRecord
import org.springframework.stereotype.Component

@Component
class FirstSaleNotificationPayloadFactory(
    private val businessRepository: BusinessRepository,
) {
    fun create(records: List<RevenueRecord>): Map<RevenueRecord, FirstSaleNotificationPayload> {
        val names = businessRepository.findAllById(records.map { it.businessId }.toSet())
            .associate { it.id to it.name }
        return records.associateWith { record ->
            val name = names[record.businessId] ?: FirstSaleNotificationPayload.fallbackBusinessName(record.businessId)
            FirstSaleNotificationPayload.of(record, name)
        }
    }
}
