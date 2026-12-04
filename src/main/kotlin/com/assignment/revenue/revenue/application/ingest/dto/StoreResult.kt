package com.assignment.revenue.revenue.application.ingest.dto

/** 트랜잭션 하나로 저장한 결과. 레코드별 결과와 새로 만든 알림 대기 행 수를 담는다. */
data class StoreResult(val outcomes: List<RecordOutcome>, val notificationsCreated: Int)
