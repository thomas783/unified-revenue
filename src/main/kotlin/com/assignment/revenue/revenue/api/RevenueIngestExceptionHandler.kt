package com.assignment.revenue.revenue.api

import com.assignment.revenue.revenue.application.ingest.IngestRetryExhaustedException
import com.assignment.revenue.revenue.application.ingest.InvalidIngestRequestException
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
class RevenueIngestExceptionHandler {

    @ExceptionHandler(InvalidIngestRequestException::class)
    fun handleInvalidRequest(e: InvalidIngestRequestException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.message)

    @ExceptionHandler(IngestRetryExhaustedException::class)
    fun handleRetryExhausted(e: IngestRetryExhaustedException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.message)
}
