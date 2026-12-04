package com.assignment.revenue.deposit.domain

/** 입금예정일 보강 상태(docs/ERD.md 3.2절). 컬럼의 CHECK 제약과 같은 값이다. */
enum class DepositStatus {
    PENDING,
    DONE,

    /** 외부 조회처럼 실패할 수 있는 계산이 생길 때를 위해 스키마에만 둔다. 지금 계산에는 실패 경로가 없다(docs/DESIGN_DECISIONS.md D-01). */
    FAILED,
    WAITING_CALENDAR,
}
