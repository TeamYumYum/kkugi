package com.nyamnyam.feature.meal.ui.mealedit

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.MealVersionConflictException
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

internal val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

/** 지금의 한국 시각. 오늘인지는 저장·삭제 직전마다 이 값으로 다시 판단한다(REQ-MEAL-09) */
internal fun koreaNow(clock: Clock): LocalDateTime = ZonedDateTime.now(clock).withZoneSameInstant(KOREA).toLocalDateTime()

/** 수정·삭제 실패를 화면이 다루는 갈래로 나눈 것(API 규약 11장의 코드 기준) */
internal enum class MealMutationFailure {
    /** 연결 실패. 오프라인에서는 보내지 않고 안내만 한다(REQ-MEAL-13) */
    NETWORK,

    /** `MEAL_PAST_DAY_LOCKED`. 서버가 지난 날짜로 판단했다 */
    LOCKED,

    /** `NOT_FOUND`, `MEAL_ALREADY_DELETED` */
    GONE,

    /** `CONFLICT`. 같은 식사의 다른 변경과 겹쳐 아무것도 바뀌지 않았다 */
    CONFLICT,

    /**
     * `MEAL_VERSION_CONFLICT`([MealVersionConflictException]). 회원이 본 뒤 다른 기기나 요청이 식사를 먼저 바꿔 아무것도 바뀌지 않았다.
     * 덮어쓰지 않고 최신 식사를 보여 준 뒤 회원이 다시 정하게 한다
     */
    VERSION_CONFLICT,

    /** `IDEMPOTENCY_KEY_IN_PROGRESS`. 같은 요청이 아직 서버에서 처리 중이다. 같은 키로 잠시 뒤 다시 보내면 된다 */
    IN_PROGRESS,

    /** `IDEMPOTENCY_KEY_CONFLICT`. 같은 키로 다른 내용을 보냈다. 다음 시도는 새 키를 쓴다 */
    KEY_REUSED,

    /** `MEAL_EATEN_AT_OUT_OF_RANGE` */
    TIME,

    /** `MEAL_ITEM_REQUIRED` */
    NO_ITEMS,

    /** `INVALID_INPUT`. 제공하지 않게 된 음식 ID도 여기에 든다 */
    INVALID,

    /** `UNAUTHORIZED`. 로그인 화면 이동은 :app의 인증 감시가 맡는다 */
    AUTH,

    OTHER,
}

internal fun Exception.toMealMutationFailure(): MealMutationFailure =
    if (this is MealVersionConflictException) MealMutationFailure.VERSION_CONFLICT else apiFailureOf((this as? ApiException)?.code)

private fun apiFailureOf(code: String?): MealMutationFailure =
    when (code) {
        ApiException.NETWORK -> MealMutationFailure.NETWORK
        "MEAL_PAST_DAY_LOCKED" -> MealMutationFailure.LOCKED
        "NOT_FOUND", "MEAL_ALREADY_DELETED" -> MealMutationFailure.GONE
        "CONFLICT" -> MealMutationFailure.CONFLICT
        "MEAL_VERSION_CONFLICT" -> MealMutationFailure.VERSION_CONFLICT
        "IDEMPOTENCY_KEY_IN_PROGRESS" -> MealMutationFailure.IN_PROGRESS
        "IDEMPOTENCY_KEY_CONFLICT" -> MealMutationFailure.KEY_REUSED
        "MEAL_EATEN_AT_OUT_OF_RANGE" -> MealMutationFailure.TIME
        "MEAL_ITEM_REQUIRED" -> MealMutationFailure.NO_ITEMS
        "INVALID_INPUT" -> MealMutationFailure.INVALID
        "UNAUTHORIZED" -> MealMutationFailure.AUTH
        else -> MealMutationFailure.OTHER
    }

/**
 * 같은 의도를 다시 보낼 때 `Idempotency-Key`를 그대로 써도 되는 실패인지. 응답을 받지 못했거나(연결 실패, 서버 오류) 서버가 아무것도
 * 바꾸지 않고 다시 보내라고 한 경우다. 버전 충돌·삭제·지난 날짜·키 충돌 뒤에는 의도가 바뀌므로 새 키를 쓴다.
 */
internal val MealMutationFailure.keepsIdempotencyKey: Boolean
    get() =
        when (this) {
            MealMutationFailure.VERSION_CONFLICT,
            MealMutationFailure.GONE,
            MealMutationFailure.LOCKED,
            MealMutationFailure.KEY_REUSED,
            -> false
            else -> true
        }

/** 화면에 그대로 머무는 실패의 안내. [MealMutationFailure.LOCKED]와 [MealMutationFailure.GONE]은 화면 상태를 바꾼다 */
internal fun MealMutationFailure.message(action: String): String =
    when (this) {
        MealMutationFailure.NETWORK -> "인터넷에 연결되지 않아 ${action}하지 못했어요. 연결을 확인한 뒤 다시 시도해 주세요."
        MealMutationFailure.CONFLICT -> "다른 변경과 겹쳐 ${action}하지 못했어요. 바뀐 것은 없으니 다시 시도해 주세요."
        MealMutationFailure.VERSION_CONFLICT ->
            "그사이 다른 기기에서 이 식사가 바뀌어 ${action}하지 않았어요. 최신 내용을 확인한 뒤 다시 ${action}해 주세요."
        MealMutationFailure.IN_PROGRESS -> "앞서 보낸 $action 요청을 아직 처리하고 있어요. 잠시 뒤 다시 시도해 주세요."
        MealMutationFailure.KEY_REUSED -> "$action 요청이 겹쳤어요. 바뀐 것은 없으니 다시 시도해 주세요."
        MealMutationFailure.TIME -> "식사 시각을 오늘의 현재 시각 이전으로 다시 정해 주세요."
        MealMutationFailure.NO_ITEMS -> "음식을 한 개 이상 담아 주세요."
        MealMutationFailure.INVALID -> "입력한 내용을 확인해 주세요. 목록에서 빠진 음식이면 다시 검색해 담아 주세요."
        MealMutationFailure.AUTH -> "로그인이 필요해요. 다시 로그인한 뒤 시도해 주세요."
        MealMutationFailure.LOCKED -> "지난 날짜의 식사는 ${action}할 수 없어요."
        MealMutationFailure.GONE -> "이미 지웠거나 찾을 수 없는 기록이에요."
        MealMutationFailure.OTHER -> "${action}하지 못했어요. 잠시 뒤 다시 시도해 주세요."
    }
