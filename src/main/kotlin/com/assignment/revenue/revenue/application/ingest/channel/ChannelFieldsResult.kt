package com.assignment.revenue.revenue.application.ingest.channel

import com.assignment.revenue.revenue.domain.ChannelDetail

/** 채널 필드 처리 결과. Invalid면 그 레코드만 INVALID가 된다. */
sealed interface ChannelFieldsResult {
    data class Valid(val detail: ChannelDetail) : ChannelFieldsResult

    data class Invalid(val reason: String) : ChannelFieldsResult
}
