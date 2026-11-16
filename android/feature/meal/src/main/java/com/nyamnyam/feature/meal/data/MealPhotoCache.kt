package com.nyamnyam.feature.meal.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** 프로세스 메모리에만 두는 식사 ID별 LRU 캐시. 바이트 합계는 16MiB를 넘지 않는다. */
@Singleton
class MealPhotoCache internal constructor(
    private val maxBytes: Int,
) {
    @Inject
    constructor() : this(16 * 1024 * 1024)

    private val stateLock = Any()
    private val mealLocks = mutableMapOf<Long, MealLock>()
    private val entries = LinkedHashMap<Long, ByteArray>(16, 0.75f, true)
    private var byteCount = 0

    /** 같은 식사의 받기와 무효화만 직렬화한다. 다른 식사는 동시에 받으며, 실패는 저장하지 않는다. */
    suspend fun load(
        mealId: Long,
        download: suspend () -> ByteArray,
    ): ByteArray =
        withMealLock(mealId) {
            synchronized(stateLock) { entries[mealId] }?.let { return@withMealLock it }
            val bytes = download()
            synchronized(stateLock) {
                if (bytes.size <= maxBytes) {
                    while (byteCount + bytes.size > maxBytes) {
                        val oldest = entries.entries.iterator()
                        byteCount -= oldest.next().value.size
                        oldest.remove()
                    }
                    entries[mealId] = bytes
                    byteCount += bytes.size
                }
            }
            bytes
        }

    suspend fun invalidate(mealId: Long) =
        withMealLock(mealId) {
            synchronized(stateLock) {
                entries.remove(mealId)?.let { byteCount -= it.size }
                Unit
            }
        }

    private suspend fun <T> withMealLock(
        mealId: Long,
        action: suspend () -> T,
    ): T {
        val lock =
            synchronized(stateLock) {
                mealLocks.getOrPut(mealId) { MealLock() }.also { it.users++ }
            }
        try {
            return lock.mutex.withLock { action() }
        } finally {
            synchronized(stateLock) {
                // 대기 중인 요청도 센다. 취소된 요청과 사용을 마친 잠금은 남기지 않는다.
                lock.users--
                if (lock.users == 0) mealLocks.remove(mealId)
            }
        }
    }

    private class MealLock {
        val mutex = Mutex()
        var users = 0
    }
}
