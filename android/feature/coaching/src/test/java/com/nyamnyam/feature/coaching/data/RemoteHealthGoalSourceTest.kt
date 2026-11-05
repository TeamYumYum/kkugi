package com.nyamnyam.feature.coaching.data

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseMemberProfileResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.MemberDeviceRequest
import com.nyamnyam.core.network.generated.model.OnboardingRequest
import com.nyamnyam.core.network.generated.model.ProfileAvatarRequest
import com.nyamnyam.core.network.generated.model.ProfileUpdateRequest
import com.nyamnyam.core.network.service.MemberService
import com.nyamnyam.feature.coaching.data.model.HealthGoal
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.decodeFromString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.Response
import java.io.IOException

/** T24. 체중 칩 색에 쓰는 건강 목표를 프로필 조회로 읽고, 실패하면 null이다(2026-11-03 화면 결정) */
class RemoteHealthGoalSourceTest {
    @Test
    fun readsGoalFromProfile() =
        runTest {
            val source = RemoteHealthGoalSource(FakeMemberService { Response.success(NetworkJson.decodeFromString(PROFILE)) })

            assertEquals(HealthGoal.LOSE, source.current())
        }

    @Test
    fun failure_isNull() =
        runTest {
            val serverError =
                FakeMemberService {
                    Response.error(
                        500,
                        """{"success":false,"data":null,"error":{"code":"INTERNAL_ERROR","message":"m"}}"""
                            .toResponseBody("application/json".toMediaType()),
                    )
                }
            val offline = FakeMemberService { throw IOException("연결 끊김") }

            assertNull(RemoteHealthGoalSource(serverError).current())
            assertNull(RemoteHealthGoalSource(offline).current())
        }

    private class FakeMemberService(
        private val profile: suspend () -> Response<ApiResponseMemberProfileResponse>,
    ) : MemberService {
        override suspend fun completeOnboarding(body: OnboardingRequest): Response<ApiResponseMemberProfileResponse> = error("not used")

        override suspend fun getProfile(): Response<ApiResponseMemberProfileResponse> = profile()

        override suspend fun updateProfile(body: ProfileUpdateRequest): Response<ApiResponseMemberProfileResponse> = error("not used")

        override suspend fun changeAvatar(body: ProfileAvatarRequest): Response<ApiResponseMemberProfileResponse> = error("not used")

        override suspend fun withdraw(): Response<ApiResponseVoid> = error("not used")

        override suspend fun registerDevice(
            installId: String,
            body: MemberDeviceRequest,
        ): Response<ApiResponseVoid> = error("not used")

        override suspend fun unregisterDevice(installId: String): Response<ApiResponseVoid> = error("not used")
    }

    private companion object {
        val PROFILE =
            """
            {"success":true,"data":{"nickname":"지현","healthGoal":"LOSE","gender":"FEMALE","birthDate":"1998-03-14","heightCm":163.00,
            "startWeightKg":61.40,"activityLevel":"MODERATE","avatar":"FRONT","onboardedAt":"2026-10-20T10:00:00+09:00"},"error":null}
            """.trimIndent()
    }
}
