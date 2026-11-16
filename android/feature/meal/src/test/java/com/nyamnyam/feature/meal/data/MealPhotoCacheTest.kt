package com.nyamnyam.feature.meal.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MealPhotoCacheTest {
    @Test
    fun differentMealsDownloadWithoutWaitingForEachOther() =
        runTest {
            val cache = MealPhotoCache(16)
            val firstGate = CompletableDeferred<Unit>()
            val secondGate = CompletableDeferred<Unit>()
            var started = 0
            val first =
                async {
                    cache.load(7) {
                        started++
                        firstGate.await()
                        byteArrayOf(7)
                    }
                }
            val second =
                async {
                    cache.load(8) {
                        started++
                        secondGate.await()
                        byteArrayOf(8)
                    }
                }
            runCurrent()
            assertEquals(2, started)
            secondGate.complete(Unit)
            runCurrent()
            assertTrue(second.isCompleted)
            assertFalse(first.isCompleted)
            assertArrayEquals(byteArrayOf(8), second.await())
            firstGate.complete(Unit)
            assertArrayEquals(byteArrayOf(7), first.await())
            assertArrayEquals(byteArrayOf(7), cache.load(7) { error("first is cached") })
            assertArrayEquals(byteArrayOf(8), cache.load(8) { error("second is cached") })
        }

    @Test
    fun invalidationWaitsOnlyForItsMeal() =
        runTest {
            val cache = MealPhotoCache(16)
            cache.load(8) { byteArrayOf(8) }
            val gate = CompletableDeferred<Unit>()
            val request =
                async {
                    cache.load(7) {
                        gate.await()
                        byteArrayOf(1)
                    }
                }
            runCurrent()
            val invalidation = async { cache.invalidate(7) }
            val otherInvalidation = async { cache.invalidate(8) }
            runCurrent()
            assertFalse(invalidation.isCompleted)
            assertTrue(otherInvalidation.isCompleted)
            gate.complete(Unit)
            request.await()
            invalidation.await()
            assertArrayEquals(byteArrayOf(2), cache.load(7) { byteArrayOf(2) })
            assertArrayEquals(byteArrayOf(9), cache.load(8) { byteArrayOf(9) })
        }

    @Test
    fun cancelledWaiterDoesNotReleaseActiveMealLock() =
        runTest {
            val cache = MealPhotoCache(16)
            val gate = CompletableDeferred<Unit>()
            var calls = 0
            val first =
                async {
                    cache.load(7) {
                        calls++
                        gate.await()
                        byteArrayOf(1)
                    }
                }
            runCurrent()
            val waiter = async { cache.load(7) { error("cancelled waiter must not download") } }
            runCurrent()
            waiter.cancel()
            waiter.join()
            val last =
                async {
                    cache.load(7) {
                        calls++
                        byteArrayOf(2)
                    }
                }
            runCurrent()
            assertEquals(1, calls)
            gate.complete(Unit)
            assertArrayEquals(first.await(), last.await())
            assertEquals(1, calls)
        }

    @Test
    fun cancelledDownloadCanBeRetried() =
        runTest {
            val cache = MealPhotoCache(16)
            val gate = CompletableDeferred<Unit>()
            val request =
                async {
                    cache.load(7) {
                        gate.await()
                        byteArrayOf(1)
                    }
                }
            runCurrent()
            request.cancel()
            request.join()
            assertArrayEquals(byteArrayOf(2), cache.load(7) { byteArrayOf(2) })
        }

    @Test
    fun concurrentRequestsDownloadOnce() =
        runTest {
            val cache = MealPhotoCache(16)
            val gate = CompletableDeferred<Unit>()
            var calls = 0
            val first =
                async {
                    cache.load(7) {
                        calls++
                        gate.await()
                        byteArrayOf(1, 2)
                    }
                }
            val second =
                async {
                    cache.load(7) {
                        calls++
                        byteArrayOf(3)
                    }
                }
            runCurrent()
            gate.complete(Unit)
            assertArrayEquals(first.await(), second.await())
            assertEquals(1, calls)
        }

    @Test
    fun evictsLeastRecentlyUsedByBytesAndSkipsOversize() =
        runTest {
            val cache = MealPhotoCache(4)
            cache.load(1) { byteArrayOf(1, 1) }
            cache.load(2) { byteArrayOf(2, 2) }
            cache.load(1) { error("cache hit") }
            cache.load(3) { byteArrayOf(3, 3) }
            cache.load(4) { ByteArray(5) }
            assertArrayEquals(byteArrayOf(1, 1), cache.load(1) { error("oversize must not evict") })
            var calls = 0
            cache.load(2) {
                calls++
                byteArrayOf(2, 2)
            }
            cache.load(4) {
                calls++
                ByteArray(5)
            }
            assertEquals(2, calls)
        }

    @Test
    fun invalidationAfterInflightDownloadRemovesOnlyThatMeal() =
        runTest {
            val cache = MealPhotoCache(16)
            cache.load(8) { byteArrayOf(8) }
            val gate = CompletableDeferred<Unit>()
            val request =
                async {
                    cache.load(7) {
                        gate.await()
                        byteArrayOf(1)
                    }
                }
            runCurrent()
            val invalidation = async { cache.invalidate(7) }
            runCurrent()
            gate.complete(Unit)
            request.await()
            invalidation.await()
            assertArrayEquals(byteArrayOf(2), cache.load(7) { byteArrayOf(2) })
            assertArrayEquals(byteArrayOf(8), cache.load(8) { error("other meal remains") })
        }

    @Test
    fun failedDownloadCanBeRetried() =
        runTest {
            val cache = MealPhotoCache(16)
            runCatching { cache.load(7) { error("network failure") } }
            assertArrayEquals(byteArrayOf(2), cache.load(7) { byteArrayOf(2) })
        }
}
