package com.assignment.revenue.revenue.application.ingest.dto

import com.assignment.revenue.revenue.domain.RevenueRecord

/** 새로 저장된 승인 레코드와 그 매출 행의 id. */
data class StoredApproval(val record: RevenueRecord, val revenueId: Long)
