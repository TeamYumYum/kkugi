package com.nyamnyam.feature.member.data.model

/**
 * 입력값 하나를 규칙으로 확인한 결과. 맞으면 서버에 보낼 정리된 값을, 틀리면 화면이 안내할 오류를 담는다.
 * 폰의 확인은 선검증이고 최종 확인은 서버다(ADR-0016, 모델 문서 4장).
 */
sealed interface InputCheck<out T, out E> {
    data class Valid<T>(
        val value: T,
    ) : InputCheck<T, Nothing>

    data class Invalid<E>(
        val error: E,
    ) : InputCheck<Nothing, E>
}

/** 맞은 값이면 그 값을, 틀렸으면 null을 돌려준다. */
fun <T> InputCheck<T, *>.valueOrNull(): T? = (this as? InputCheck.Valid<T>)?.value

/** 틀렸으면 그 오류를, 맞았으면 null을 돌려준다. */
fun <E> InputCheck<*, E>.errorOrNull(): E? = (this as? InputCheck.Invalid<E>)?.error
