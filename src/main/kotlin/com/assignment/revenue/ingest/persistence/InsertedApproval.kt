package com.assignment.revenue.ingest.persistence

import com.assignment.revenue.ingest.domain.RecordKey

/** 이번 요청에서 새로 저장된 승인의 id와 키. */
data class InsertedApproval(val id: Long, val key: RecordKey)
