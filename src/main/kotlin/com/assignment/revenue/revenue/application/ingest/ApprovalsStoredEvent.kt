package com.assignment.revenue.revenue.application.ingest

import com.assignment.revenue.revenue.application.ingest.dto.StoredApproval

/**
 * 적재 트랜잭션이 새로 저장한 승인. 트랜잭션 안에서 동기로 발행하므로, 받는 쪽이 같은 트랜잭션에서 쓴 행은 매출 행과 함께
 * 커밋되거나 롤백된다. 매출 쪽은 누가 받는지 모른다. 지금은 첫 매출 알림(FirstSaleNotificationEnqueuer)이 받는다.
 */
data class ApprovalsStoredEvent(val approvals: List<StoredApproval>)
