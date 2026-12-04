package com.assignment.revenue.deposit.persistence

/** 입금예정일을 채우는 테이블. 승인(revenue)과 취소(revenue_claim)는 같은 규칙으로 계산한다(docs/SPEC_DECISIONS.md S-08). */
enum class DepositTable(val tableName: String) {
    REVENUE("revenue"),
    REVENUE_CLAIM("revenue_claim"),
}
