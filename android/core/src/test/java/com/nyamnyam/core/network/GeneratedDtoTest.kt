package com.nyamnyam.core.network

import com.nyamnyam.core.network.generated.model.ApiResponseLoginResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutSessionUploadResponse
import com.nyamnyam.core.network.generated.model.WeightRecordPutRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.math.BigDecimal
import java.util.UUID

/** contracts/openapi.json에서 생성한 DTO를 [NetworkJson]으로 읽고 쓴다(ADR-09). */
class GeneratedDtoTest {
    private val loginBody = """{"success":true,"data":{"accessToken":"a","refreshToken":"r","onboarded":false,"memberId":7},"error":null}"""

    @Test
    fun decodesLoginResponse() {
        val response = NetworkJson.decodeFromString<ApiResponseLoginResponse>(loginBody)

        assertEquals("a", response.data?.accessToken)
        assertEquals("r", response.data?.refreshToken)
        assertFalse(response.data!!.onboarded)
        assertEquals(7L, response.data!!.memberId)
    }

    @Test
    fun ignoresUnknownFields() {
        val body = loginBody.replace("\"onboarded\":false", "\"onboarded\":false,\"newField\":1") + "\n"

        val response = NetworkJson.decodeFromString<ApiResponseLoginResponse>(body)

        assertEquals("a", response.data?.accessToken)
    }

    @Test
    fun writesBigDecimalAsPlainNumber() {
        val json = NetworkJson.encodeToString(WeightRecordPutRequest.serializer(), WeightRecordPutRequest(weightKg = BigDecimal("61.40")))
        val decoded = NetworkJson.decodeFromString<WeightRecordPutRequest>("""{"weightKg":175.5}""")

        assertEquals("""{"weightKg":61.40}""", json)
        assertEquals(BigDecimal("175.5"), decoded.weightKg)
    }

    @Test
    fun readsAndWritesUuidAsString() {
        val uuid = UUID.fromString("0b6c2f7e-3f1a-4c55-9a51-5c2d2f1d9e10")
        val body =
            """{"success":true,"data":{"id":7,"clientUuid":"$uuid","totalVolumeKg":1825,"newRecords":[],"newBadges":[]},"error":null}"""

        val decoded = NetworkJson.decodeFromString<ApiResponseWorkoutSessionUploadResponse>(body)

        assertEquals(uuid, decoded.data?.clientUuid)
        assertEquals("\"$uuid\"", NetworkJson.encodeToString(UuidAsStringSerializer, uuid))
    }
}
