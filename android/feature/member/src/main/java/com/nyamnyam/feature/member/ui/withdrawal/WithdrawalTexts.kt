package com.nyamnyam.feature.member.ui.withdrawal

/**
 * 탈퇴 안내 화면과 확인 대화상자 문구(S15P31E101-286 설계 결정 1·2). 대화상자는 화면 설계 `my-leave`를 따르고, 모든 문구는 해요체다.
 * 지워지는 데이터와 남는 데이터는 REQ-NF-09·Q-NF-04를 따른다. 확정 문구는 Member 관리자가 MR에서 확인한다(플랜 U3).
 */
internal object WithdrawalTexts {
    const val TITLE = "탈퇴"
    const val HEADLINE = "탈퇴하기 전에 확인해 주세요"
    const val DELETED_HEADER = "지워지는 데이터"
    val DELETED_ITEMS =
        listOf(
            "프로필과 카카오·Google 로그인 연결",
            "사진 없이 남긴 식사 기록",
            "운동 기록, 루틴, 운동 일정",
            "체중 기록과 목표",
            "꾸기, 배지, 스트릭",
            "이 폰에 남은 보내지 않은 운동 기록",
        )
    const val KEPT_HEADER = "남는 데이터"
    const val KEPT_BODY =
        "식사 사진, 사진 인식 결과, 내가 고친 값은 누구의 기록인지 알 수 없게 바꾼 뒤 서비스를 마칠 때까지 보관해요. " +
            "음식 인식을 더 정확하게 만드는 데 써요."
    const val IRREVERSIBLE =
        "탈퇴는 되돌릴 수 없어요. 같은 계정으로 다시 로그인해도 이전 기록은 돌아오지 않고 새 회원으로 시작해요."
    const val WITHDRAW = "탈퇴하기"
    const val FAILED = "탈퇴하지 못했어요. 연결을 확인하고 잠시 뒤 다시 시도해 주세요"

    const val CONFIRM_TITLE = "정말 탈퇴할까요?"
    const val CONFIRM_DESCRIPTION = "탈퇴하면 다시 로그인해도 기록을 되돌릴 수 없어요."
    const val CONFIRM_LOSS_RECORDS = "식사·운동·체중 기록"
    const val CONFIRM_LOSS_KKUGI = "꾸기와 배지, 스트릭"
    const val CONFIRM = "탈퇴하기"
    const val KEEP_USING = "계속 쓸게요"
}
