package com.assignment.revenue.revenue.application.ingest

/** 요청 전체를 거부하는 오류(본문이 배열이 아니거나 건수 상한을 넘음). 400으로 응답한다. */
class InvalidIngestRequestException(message: String) : RuntimeException(message)
