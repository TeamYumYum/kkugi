package com.nyamnyam.feature.member.ui.my

import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.ui.profile.ProfileExit
import java.math.BigDecimal

/** 마이 화면이 프로필을 서버에서 읽은 상태. */
enum class MyStatus {
    LOADING,

    /** 처음 읽지 못했다. 프로필 자리에 안내와 다시 시도 버튼을 둔다 */
    LOAD_FAILED,

    /** 읽었다. 이 뒤의 새로고침이 실패해도 읽은 값을 그대로 보여 준다 */
    READY,
}

/**
 * [MyScreen]이 그리는 불변 상태.
 *
 * @property profile 서버에서 읽은 프로필. 읽기 전이나 처음 읽기에 실패하면 null이다
 * @property latestWeightKg 현재 몸무게. 가장 최근 체중 기록이고 기록이 없으면 시작 체중이다(S15P31E101-237). 읽지 못했으면 null이고 몸무게 칸만
 *   비워 둔다. 프로필의 시작 체중으로 대신하지 않는다. 다시 두 값이 섞이기 때문이다
 * @property dailyTargetKcal 하루 목표 칼로리(Coaching 계획, S15P31E101-333). 아직 읽지 못했으면 null이고 칸에 "—"를 둔다
 * @property isLoggingOut 로그아웃 중. 그동안 로그아웃을 다시 누를 수 없다
 * @property loggedOut 로그아웃을 마쳤다. :app이 로그인 상태를 보고 로그인 화면으로 보낸다
 * @property exit 화면을 떠나야 하는 이유. 화면 회전에도 남도록 이벤트가 아니라 상태로 든다. 프로필 화면과 뜻이 같다
 */
data class MyUiState(
    val status: MyStatus = MyStatus.LOADING,
    val profile: MemberProfile? = null,
    val latestWeightKg: BigDecimal? = null,
    val dailyTargetKcal: Int? = null,
    val isLoggingOut: Boolean = false,
    val loggedOut: Boolean = false,
    val exit: ProfileExit? = null,
)

/** 화면이 한 번만 처리하는 일. */
sealed interface MyEvent {
    /** 프로필이나 현재 몸무게를 읽지 못했다. 보이던 값은 두고 다시 시도할 수 있게 안내한다 */
    data object RefreshFailed : MyEvent
}
