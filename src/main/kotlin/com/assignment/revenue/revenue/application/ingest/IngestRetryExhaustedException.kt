package com.assignment.revenue.revenue.application.ingest

/** 잠금 충돌로 재시도를 모두 실패한 경우. 503으로 응답하며, 같은 요청을 다시 보내도 안전하다. */
class IngestRetryExhaustedException(cause: Throwable) :
    RuntimeException("동시에 들어온 요청과 충돌해 처리하지 못했습니다. 같은 요청을 다시 보내 주세요.", cause)
