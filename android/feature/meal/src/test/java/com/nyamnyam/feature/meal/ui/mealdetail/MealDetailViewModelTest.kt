package com.nyamnyam.feature.meal.ui.mealdetail

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.FakeMealDetailRepository
import com.nyamnyam.feature.meal.data.FakeMealDetailRepository.Companion.detail
import com.nyamnyam.feature.meal.data.FakeMealDetailRepository.Companion.photo
import com.nyamnyam.feature.meal.data.FakeMealDetailRepository.Companion.photoUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * 플랜 S15P31E101-255의 인수 테스트 T5에서 T12까지와 S15P31E101-388의 T5에서 T7까지. ViewModel은 Hilt 없이 생성자로 만든다(ADR-06).
 * 시계는 한국 시간 2026-10-26(월) 09:00에 고정한다. UTC로는 10-26 00:00이다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MealDetailViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = Clock.fixed(Instant.parse("2026-10-26T00:00:00Z"), ZoneOffset.UTC)
    private val repository = FakeMealDetailRepository()
    private val photoBytes = byteArrayOf(9, 8, 7)

    @Before
    fun setUp() {
        // viewModelScope는 Dispatchers.Main을 쓴다. 단위 테스트에서는 테스트 디스패처로 바꾼다
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = MealDetailViewModel(42, repository, clock)

    @Test
    fun loadsDetailThenPhoto() =
        runTest {
            repository.meal = detail(photo = photo(recognitionId = 7))
            repository.photos[photoUrl(7)] = photoBytes

            val viewModel = viewModel()
            assertTrue(viewModel.uiState.value.isLoading)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(listOf(42L), repository.mealRequests)
            assertEquals(42L, state.detail?.id)
            assertFalse(state.isLoading)
            assertEquals(listOf(photoUrl(7)), repository.photoRequests)
            val loaded = state.photo as MealPhotoState.Loaded
            assertArrayEquals(photoBytes, loaded.bytes)
        }

    @Test
    fun mealWithoutPhotoDoesNotRequestPhoto() =
        runTest {
            repository.meal = detail(photo = null)

            val viewModel = viewModel()
            advanceUntilIdle()

            assertTrue(repository.photoRequests.isEmpty())
            assertEquals(MealPhotoState.None, viewModel.uiState.value.photo)
        }

    @Test
    fun failureThenRetry() =
        runTest {
            repository.mealFailure = ApiException(status = null, code = ApiException.NETWORK)
            val viewModel = viewModel()
            advanceUntilIdle()

            assertEquals(MealDetailFailure.NETWORK, viewModel.uiState.value.failure)
            assertNull(viewModel.uiState.value.detail)

            repository.mealFailure = null
            repository.meal = detail()
            viewModel.onRetry()
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.failure)
            assertEquals(
                42L,
                viewModel.uiState.value.detail
                    ?.id,
            )
            assertFalse(viewModel.uiState.value.offline)
        }

    @Test
    fun notFoundShowsGone() =
        runTest {
            repository.mealFailure = ApiException(status = 404, code = "NOT_FOUND")
            val viewModel = viewModel()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(state.gone)
            assertNull(state.detail)
            assertNull(state.failure)
        }

    @Test
    fun resumeRefreshesDetail() =
        runTest {
            repository.meal = detail(photo = photo(recognitionId = 7))
            repository.photos[photoUrl(7)] = photoBytes
            val viewModel = viewModel()
            advanceUntilIdle()
            // 만들어진 직후의 첫 RESUME은 첫 불러오기와 겹치므로 건너뛴다
            viewModel.onResumed()
            advanceUntilIdle()
            assertEquals(1, repository.mealRequests.size)

            repository.meal = detail(eatenAt = LocalDateTime.of(2026, 10, 26, 13, 0), photo = photo(recognitionId = 7))
            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(2, repository.mealRequests.size)
            assertEquals(
                LocalDateTime.of(2026, 10, 26, 13, 0),
                viewModel.uiState.value.detail
                    ?.eatenAt,
            )
            // 같은 사진은 다시 받지 않는다
            assertEquals(listOf(photoUrl(7)), repository.photoRequests)
            assertTrue(viewModel.uiState.value.photo is MealPhotoState.Loaded)
        }

    @Test
    fun refreshFailureKeepsDetail() =
        runTest {
            repository.meal = detail()
            val viewModel = viewModel()
            advanceUntilIdle()
            viewModel.onResumed()

            repository.mealFailure = ApiException(status = null, code = ApiException.NETWORK)
            viewModel.onResumed()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(42L, state.detail?.id)
            assertNull(state.failure)
            assertTrue(state.offline)
            assertEquals(MealDetailEvent.RefreshFailed(MealDetailFailure.NETWORK), viewModel.events.first())
        }

    @Test
    fun refreshNotFoundShowsGone() =
        runTest {
            repository.meal = detail()
            val viewModel = viewModel()
            advanceUntilIdle()
            viewModel.onResumed()

            repository.mealFailure = ApiException(status = 404, code = "NOT_FOUND")
            viewModel.onResumed()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.gone)
            assertNull(viewModel.uiState.value.detail)
        }

    @Test
    fun photoFailureThenRetry() =
        runTest {
            repository.meal = detail(photo = photo(recognitionId = 7))
            repository.photoFailure = ApiException(status = null, code = ApiException.NETWORK)
            val viewModel = viewModel()
            advanceUntilIdle()

            assertEquals(MealPhotoState.Failed, viewModel.uiState.value.photo)
            assertEquals(
                42L,
                viewModel.uiState.value.detail
                    ?.id,
            )

            repository.photoFailure = null
            repository.photos[photoUrl(7)] = photoBytes
            viewModel.onRetryPhoto()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.photo is MealPhotoState.Loaded)
        }

    @Test
    fun canChangeOnlyToday() =
        runTest {
            repository.meal = detail(eatenAt = LocalDateTime.of(2026, 10, 26, 8, 0))
            val today = viewModel()
            advanceUntilIdle()
            assertTrue(today.uiState.value.canChange)

            // 다시 부르다 연결이 끊기면 수정·삭제를 막는다
            today.onResumed()
            repository.mealFailure = ApiException(status = null, code = ApiException.NETWORK)
            today.onResumed()
            advanceUntilIdle()
            assertFalse(today.uiState.value.canChange)

            repository.mealFailure = null
            repository.meal = detail(eatenAt = LocalDateTime.of(2026, 10, 25, 23, 59))
            val yesterday = viewModel()
            advanceUntilIdle()
            assertFalse(yesterday.uiState.value.isTodayMeal)
            assertFalse(yesterday.uiState.value.canChange)
        }

    @Test
    fun photoLoadedFromUrl() =
        runTest {
            val url = "https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/meal-photos/2026/10/a.jpeg?X-Amz-Signature=abc"
            repository.meal = detail(photo = photo(recognitionId = 7, photoUrl = url))
            repository.photos[url] = photoBytes

            val viewModel = viewModel()
            advanceUntilIdle()

            assertEquals(listOf(url), repository.photoRequests)
            val loaded = viewModel.uiState.value.photo as MealPhotoState.Loaded
            assertEquals(7L, loaded.recognitionId)
            assertArrayEquals(photoBytes, loaded.bytes)
        }

    @Test
    fun expiredUrlReloadsDetailOnce() =
        runTest {
            val expired = ApiException(status = 403, code = ApiException.PHOTO_URL_EXPIRED)
            // 첫 주소는 만료됐고, 다시 읽은 상세에는 같은 사진의 새 주소가 있다
            repository.meal = detail(photo = photo(recognitionId = 7, photoUrl = photoUrl(7, version = 1)))
            repository.nextMeals += detail(photo = photo(recognitionId = 7, photoUrl = photoUrl(7, version = 1)))
            repository.nextMeals += detail(photo = photo(recognitionId = 7, photoUrl = photoUrl(7, version = 2)))
            repository.photoFailures[photoUrl(7, version = 1)] = expired
            repository.photos[photoUrl(7, version = 2)] = photoBytes

            val viewModel = viewModel()
            advanceUntilIdle()

            assertEquals(2, repository.mealRequests.size)
            assertEquals(listOf(photoUrl(7, version = 1), photoUrl(7, version = 2)), repository.photoRequests)
            val loaded = viewModel.uiState.value.photo as MealPhotoState.Loaded
            assertArrayEquals(photoBytes, loaded.bytes)

            // 새 주소도 만료되면 상세를 한 번만 더 읽고 실패로 둔다. 더 반복하지 않는다
            val stillExpired =
                FakeMealDetailRepository().apply {
                    meal = detail(photo = photo(recognitionId = 7, photoUrl = photoUrl(7, version = 1)))
                    nextMeals += detail(photo = photo(recognitionId = 7, photoUrl = photoUrl(7, version = 1)))
                    nextMeals += detail(photo = photo(recognitionId = 7, photoUrl = photoUrl(7, version = 2)))
                    photoFailures[photoUrl(7, version = 1)] = expired
                    photoFailures[photoUrl(7, version = 2)] = expired
                }
            val again = MealDetailViewModel(42, stillExpired, clock)
            advanceUntilIdle()

            assertEquals(MealPhotoState.Failed, again.uiState.value.photo)
            assertEquals(2, stillExpired.mealRequests.size)
            assertEquals(listOf(photoUrl(7, version = 1), photoUrl(7, version = 2)), stillExpired.photoRequests)
        }

    @Test
    fun legacyPhotoWithoutUrl() =
        runTest {
            repository.meal = detail(photo = photo(recognitionId = 7, photoUrl = null))

            val viewModel = viewModel()
            advanceUntilIdle()

            assertTrue(repository.photoRequests.isEmpty())
            assertEquals(MealPhotoState.Preparing, viewModel.uiState.value.photo)

            // 사진 다시 시도도 주소가 없으면 요청하지 않는다
            viewModel.onRetryPhoto()
            advanceUntilIdle()
            assertTrue(repository.photoRequests.isEmpty())
            assertEquals(MealPhotoState.Preparing, viewModel.uiState.value.photo)
        }

    @Test
    fun nonExpiredPhotoFailureDoesNotReloadDetail() =
        runTest {
            for (code in listOf(ApiException.NETWORK, ApiException.UNKNOWN)) {
                val repository =
                    FakeMealDetailRepository().apply {
                        meal = detail(photo = photo(recognitionId = 7))
                        photoFailures[photoUrl(7)] = ApiException(status = null, code = code)
                    }
                val viewModel = MealDetailViewModel(42, repository, clock)
                advanceUntilIdle()

                assertEquals(code, MealPhotoState.Failed, viewModel.uiState.value.photo)
                assertEquals(code, 1, repository.mealRequests.size)
                assertEquals(code, listOf(photoUrl(7)), repository.photoRequests)
            }
        }

    @Test
    fun expiredWithoutUsableFreshUrlFails() =
        runTest {
            val expired = ApiException(status = 403, code = ApiException.PHOTO_URL_EXPIRED)
            val first = detail(photo = photo(recognitionId = 7, photoUrl = photoUrl(7, version = 1)))
            val cases =
                mapOf(
                    // 다시 읽은 상세에 사진이 없다
                    "사진 없음" to FakeMealDetailRepository().apply { nextMeals += listOf(first, detail(photo = null)) },
                    // 다시 읽은 상세의 사진이 다른 사진 인식이다
                    "다른 사진" to
                        FakeMealDetailRepository().apply {
                            nextMeals += listOf(first, detail(photo = photo(recognitionId = 8, photoUrl = photoUrl(8, version = 2))))
                            photos[photoUrl(8, version = 2)] = photoBytes
                        },
                    // 상세 다시 읽기가 실패한다
                    "다시 읽기 실패" to
                        FakeMealDetailRepository().apply {
                            meal = first
                            nextMealFailures += listOf(null, ApiException(status = null, code = ApiException.NETWORK))
                        },
                )
            for ((name, repository) in cases) {
                repository.photoFailures[photoUrl(7, version = 1)] = expired
                val viewModel = MealDetailViewModel(42, repository, clock)
                advanceUntilIdle()

                assertEquals(name, MealPhotoState.Failed, viewModel.uiState.value.photo)
                assertEquals(name, 2, repository.mealRequests.size)
                assertEquals(name, listOf(photoUrl(7, version = 1)), repository.photoRequests)
            }
        }
}
