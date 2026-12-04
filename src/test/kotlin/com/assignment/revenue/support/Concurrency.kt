package com.assignment.revenue.support

import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/**
 * threads개 스레드에 block을 맡긴 뒤 한꺼번에 출발시키고, 스레드 번호 순서대로 결과를 돌려준다.
 * 모든 작업을 먼저 제출하고 신호 하나로 함께 풀어 주므로, 겹치는 실행이 일어날 기회가 커진다.
 */
fun <T> runConcurrently(threads: Int, block: (thread: Int) -> T): List<T> {
    val start = CountDownLatch(1)
    return Executors.newFixedThreadPool(threads).use { executor ->
        val futures = List(threads) { thread -> executor.submit(Callable { start.await(); block(thread) }) }
        start.countDown()
        futures.map { it.get() }
    }
}
