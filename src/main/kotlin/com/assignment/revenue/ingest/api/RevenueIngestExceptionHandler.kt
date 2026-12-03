package com.assignment.revenue.ingest.api

import com.assignment.revenue.ingest.application.IngestRetryExhaustedException
import com.assignment.revenue.ingest.application.InvalidIngestRequestException
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
class RevenueIngestExceptionHandler {

    @ExceptionHandler(InvalidIngestRequestException::class)
    fun handleInvalidRequest(e: InvalidIngestRequestException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.message ?: "잘못된 요청입니다.")

    @ExceptionHandler(IngestRetryExhaustedException::class)
    fun handleRetryExhausted(e: IngestRetryExhaustedException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.message ?: "잠시 뒤 다시 시도해 주세요.")
}
