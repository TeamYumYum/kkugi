package com.nyamnyam.feature.meal.ui.mealedit

import com.nyamnyam.core.network.ApiException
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
    when ((this as? ApiException)?.code) {
        ApiException.NETWORK -> MealMutationFailure.NETWORK
        "MEAL_PAST_DAY_LOCKED" -> MealMutationFailure.LOCKED
        "NOT_FOUND", "MEAL_ALREADY_DELETED" -> MealMutationFailure.GONE
        "CONFLICT" -> MealMutationFailure.CONFLICT
        "MEAL_EATEN_AT_OUT_OF_RANGE" -> MealMutationFailure.TIME
        "MEAL_ITEM_REQUIRED" -> MealMutationFailure.NO_ITEMS
        "INVALID_INPUT" -> MealMutationFailure.INVALID
        "UNAUTHORIZED" -> MealMutationFailure.AUTH
        else -> MealMutationFailure.OTHER
    }

/** 화면에 그대로 머무는 실패의 안내. [MealMutationFailure.LOCKED]와 [MealMutationFailure.GONE]은 화면 상태를 바꾼다 */
internal fun MealMutationFailure.message(action: String): String =
    when (this) {
        MealMutationFailure.NETWORK -> "인터넷에 연결되지 않아 ${action}하지 못했어요. 연결을 확인한 뒤 다시 시도해 주세요."
        MealMutationFailure.CONFLICT -> "다른 변경과 겹쳐 ${action}하지 못했어요. 바뀐 것은 없으니 다시 시도해 주세요."
        MealMutationFailure.TIME -> "식사 시각을 오늘의 현재 시각 이전으로 다시 정해 주세요."
        MealMutationFailure.NO_ITEMS -> "음식을 한 개 이상 담아 주세요."
        MealMutationFailure.INVALID -> "입력한 내용을 확인해 주세요. 목록에서 빠진 음식이면 다시 검색해 담아 주세요."
        MealMutationFailure.AUTH -> "로그인이 필요해요. 다시 로그인한 뒤 시도해 주세요."
        MealMutationFailure.LOCKED -> "지난 날짜의 식사는 ${action}할 수 없어요."
        MealMutationFailure.GONE -> "이미 지웠거나 찾을 수 없는 기록이에요."
        MealMutationFailure.OTHER -> "${action}하지 못했어요. 잠시 뒤 다시 시도해 주세요."
    }
