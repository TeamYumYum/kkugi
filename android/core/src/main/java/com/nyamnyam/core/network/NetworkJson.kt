package com.nyamnyam.core.network

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonUnquotedLiteral
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.modules.SerializersModule
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Converter
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.math.BigDecimal

/**
 * 서버 응답을 읽는 JSON 설정. 생성 DTO(ADR-09)가 이 설정으로 직렬화된다.
 * 서버가 필드를 늘려도 앱이 깨지지 않게 모르는 필드는 무시하고, null 필드는 보내지 않는다.
 * 계약의 `number`는 생성 DTO에서 `@Contextual BigDecimal`이므로 그 직렬화기를 등록한다.
 */
val NetworkJson: Json =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        serializersModule = SerializersModule { contextual(BigDecimal::class, BigDecimalAsNumberSerializer) }
    }

/** [NetworkJson]으로 생성 DTO를 읽고 쓰는 Retrofit 변환기. 기능 모듈의 Repository 테스트도 이것으로 서비스를 만든다. */
fun networkConverterFactory(): Converter.Factory = NetworkJson.asConverterFactory("application/json".toMediaType())

/** BigDecimal을 JSON 숫자로 주고받는다. 문자열로 바꾸지 않아 키 175.5가 `175.5`로 나간다. */
@OptIn(ExperimentalSerializationApi::class)
internal object BigDecimalAsNumberSerializer : KSerializer<BigDecimal> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("BigDecimal", PrimitiveKind.DOUBLE)

    override fun serialize(
        encoder: Encoder,
        value: BigDecimal,
    ) {
        if (encoder is JsonEncoder) {
            // toPlainString으로 지수 표기(1E+2) 없이 숫자 그대로 쓴다
            encoder.encodeJsonElement(JsonUnquotedLiteral(value.toPlainString()))
        } else {
            encoder.encodeString(value.toPlainString())
        }
    }

    override fun deserialize(decoder: Decoder): BigDecimal =
        if (decoder is JsonDecoder) {
            BigDecimal(decoder.decodeJsonElement().jsonPrimitive.content)
        } else {
            BigDecimal(decoder.decodeString())
        }
}
