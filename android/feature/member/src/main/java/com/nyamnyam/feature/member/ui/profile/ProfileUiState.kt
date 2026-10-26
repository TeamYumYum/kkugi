package com.nyamnyam.feature.member.ui.profile

import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.BirthDateError
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MeasureError
import com.nyamnyam.feature.member.data.model.NicknameError

/** 프로필을 서버에서 읽은 상태. */
enum class ProfileStatus {
    LOADING,

    /** 읽지 못했다. 본문 자리에 안내와 다시 시도 버튼을 둔다 */
    LOAD_FAILED,

    /** 읽었고 고칠 수 있다 */
    READY,
}

/** 프로필 화면을 떠나 다른 흐름으로 가야 하는 이유. */
enum class ProfileExit {
    /** 토큰이 통하지 않는다. 안내한 뒤 로그인으로 간다 */
    LOGIN,

    /** 서버가 온보딩 전 회원으로 본다. 온보딩으로 간다 */
    ONBOARDING,
}

/**
 * 고치는 중인 프로필. 입력은 화면에 보이는 글자 그대로 들고, 규칙 확인은 "저장하기"를 누를 때 한다.
 *
 * @property birthDate 생년월일 숫자(최대 8자리). 화면에서는 점을 넣어 보여 준다
 * @property height 키 글자. 서버 값 `163.00`은 `163`으로 보여 준다
 * @property startWeight 시작 체중 글자. 읽기만 하고 고치지 않는다. 현재 몸무게는 체중 기록 화면에서 바꾼다(S15P31E101-237)
 */
data class ProfileForm(
    val nickname: String,
    val healthGoal: HealthGoal,
    val gender: Gender,
    val birthDate: String,
    val height: String,
    val startWeight: String,
    val activityLevel: ActivityLevel,
)

/** 저장할 때 틀린 항목. null이면 문제없다. 선택지는 처음부터 서버 값이 골라져 있어 비는 일이 없다. */
data class ProfileErrors(
    val nickname: NicknameError? = null,
    val birthDate: BirthDateError? = null,
    val height: MeasureError? = null,
)

/**
 * [ProfileScreen]이 그리는 불변 상태.
 *
 * @property form 서버에서 읽은 뒤의 입력. 읽기 전에는 null이다
 * @property isSaving 프로필을 서버에 저장하는 중
 * @property exit 화면을 떠나야 하는 이유. 화면 회전에도 남도록 이벤트가 아니라 상태로 든다
 */
data class ProfileUiState(
    val status: ProfileStatus = ProfileStatus.LOADING,
    val form: ProfileForm? = null,
    val errors: ProfileErrors = ProfileErrors(),
    val isSaving: Boolean = false,
    val exit: ProfileExit? = null,
)

/** 화면이 한 번만 처리하는 일. */
sealed interface ProfileEvent {
    /** 저장했다. 저장했다고 안내한다 */
    data object Saved : ProfileEvent

    /** 저장하지 못했다. 다시 시도할 수 있게 안내한다 */
    data object SaveFailed : ProfileEvent
}
