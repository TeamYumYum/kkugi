package com.nyamnyam.feature.member.ui.profile

import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.BirthDateError
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MeasureError
import com.nyamnyam.feature.member.data.model.NicknameError
import com.nyamnyam.feature.member.data.model.ProfileAvatar

/** 프로필을 서버에서 읽은 상태. */
enum class ProfileStatus {
    LOADING,

    /** 읽지 못했다. 본문 자리에 안내와 다시 시도 버튼을 둔다 */
    LOAD_FAILED,

    /** 읽었고 고칠 수 있다 */
    READY,
}

/**
 * 프로필 수정 화면이 보이는 구역(S15P31E101-624 D5). 마이 화면의 입구마다 하나씩 대응한다.
 * 두 구역은 같은 프로필을 같은 API로 저장한다. 화면에 보이는 항목만 다르다.
 */
enum class ProfileSection {
    /** 프로필 그림과 닉네임 */
    IDENTITY,

    /** 건강 목표와 신체 정보(성별, 생년월일, 키, 활동량). 몸무게는 체중 기록으로 가는 줄만 둔다 */
    BODY,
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
 * 몸무게는 두지 않는다. 몸무게는 마이의 체중 기록에서 보고 바꾼다(S15P31E101-334).
 *
 * @property birthDate 생년월일 숫자(최대 8자리). 화면에서는 점을 넣어 보여 준다
 * @property height 키 글자. 서버 값 `163.00`은 `163`으로 보여 준다
 */
data class ProfileForm(
    val nickname: String,
    val healthGoal: HealthGoal,
    val gender: Gender,
    val birthDate: String,
    val height: String,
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
 * @property savedForm 서버에 저장되어 있는 값. 읽거나 저장할 때 맞춘다. 프로세스가 다시 만들어져 알 수 없으면 null이다
 * @property isSaving 프로필을 서버에 저장하는 중
 * @property avatar 지금 프로필 그림. 고르면 "저장하기"와 별개로 바로 저장하므로 [form] 밖에 둔다(S15P31E101-337)
 * @property isChangingAvatar 고른 그림을 서버에 저장하는 중. 그동안 다시 고를 수 없다
 * @property exit 화면을 떠나야 하는 이유. 화면 회전에도 남도록 이벤트가 아니라 상태로 든다
 */
data class ProfileUiState(
    val status: ProfileStatus = ProfileStatus.LOADING,
    val form: ProfileForm? = null,
    val errors: ProfileErrors = ProfileErrors(),
    val isSaving: Boolean = false,
    val avatar: ProfileAvatar = ProfileAvatar.FRONT,
    val isChangingAvatar: Boolean = false,
    val exit: ProfileExit? = null,
    val savedForm: ProfileForm? = null,
) {
    /**
     * 저장하지 않은 입력이 있는지(S15P31E101-624 D9). 저장 버튼을 켜고, 나갈 때 물어볼지 정한다.
     * 저장된 값을 모르면 있다고 본다. 고친 내용을 조용히 버리는 쪽보다 한 번 더 묻는 쪽이 안전하다
     */
    val isDirty: Boolean get() = form != null && form != savedForm
}

/** 화면이 한 번만 처리하는 일. */
sealed interface ProfileEvent {
    /** 저장했다. 저장했다고 안내한다 */
    data object Saved : ProfileEvent

    /** 저장하지 못했다. 다시 시도할 수 있게 안내한다 */
    data object SaveFailed : ProfileEvent

    /** 고른 그림을 저장했다 */
    data object AvatarChanged : ProfileEvent

    /** 고른 그림을 저장하지 못했다. 이전 그림을 그대로 둔다 */
    data object AvatarChangeFailed : ProfileEvent
}
