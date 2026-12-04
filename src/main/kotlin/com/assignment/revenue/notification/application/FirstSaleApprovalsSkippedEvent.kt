package com.assignment.revenue.notification.application

import com.assignment.revenue.notification.domain.FirstSaleSkipReason

/** 적재 트랜잭션에서 첫 매출 알림 후보가 되지 못한 승인 수를 이유별로 담는다. 커밋된 뒤에 지표로 센다. */
data class FirstSaleApprovalsSkippedEvent(val skippedCounts: Map<FirstSaleSkipReason, Int>)
