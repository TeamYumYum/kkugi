package com.nyamnyam.feature.member.ui.login

/**
 * 로그인 화면 문구. 제목·설명·약관 안내는 화면 설계 `login`을 따르고, 버튼 문구는 각 사 브랜드 가이드가 허용하는 문구를 쓴다.
 * 화면 설계의 "카카오로 시작하기"·"Google로 시작하기"는 카카오 로그인 디자인 가이드("카카오 로그인")와 Google 브랜딩 가이드
 * ("Continue with Google"의 번역)에 없는 문구라 바꿨다(플랜 7장).
 */
internal object LoginTexts {
    const val TITLE = "찍기만 하면\n꾸기가 챙겨요"
    const val DESCRIPTION = "식단과 운동을 알아서 정리하는\n나만의 건강 코치"
    const val KAKAO = "카카오 로그인"
    const val GOOGLE = "Google로 계속하기"
    const val RECENT = "최근 로그인"
    const val APP_NAME = "꾸기"
    const val APP_TAGLINE = "꾸준히 기록하는 뻐꾸기"
    const val HEADLINE = "찍기만 하면 꾸기가 기록해 둘게요"
    const val KKUGI_WAVING = "손 흔드는 꾸기"
    const val REVIEW_LINK = "심사용 계정으로 로그인"
    const val REVIEW_SIGNING_IN = "심사용 계정으로 로그인하는 중"
    const val REVIEW_TITLE = "테스트 계정으로 로그인"
    const val REVIEW_DESCRIPTION = "앱 심사용 계정이에요. 안내받은 아이디와 비밀번호를 넣어 주세요"
    const val REVIEW_ID = "아이디"
    const val REVIEW_PASSWORD = "비밀번호"
    const val REVIEW_CONFIRM = "로그인"
    const val TERMS = "시작하면 서비스 이용약관과 개인정보 처리방침에\n동의하는 것으로 봐요"

    fun message(message: LoginMessage): String =
        when (message) {
            LoginMessage.RETRY -> "로그인하지 못했어요. 다시 시도해 주세요"
            LoginMessage.NETWORK -> "인터넷 연결을 확인하고 다시 시도해 주세요"
            LoginMessage.NOT_CONFIGURED -> "이 빌드에는 로그인 키가 없어요. android/local.properties를 확인해 주세요"
            LoginMessage.EXPIRED -> "로그인이 만료됐어요. 다시 로그인해 주세요"
            LoginMessage.REVIEW_INVALID -> "아이디나 비밀번호가 맞지 않아요"
            LoginMessage.REVIEW_UNAVAILABLE -> "지금은 테스트 계정으로 로그인할 수 없어요"
            LoginMessage.WITHDRAWN -> "탈퇴가 끝났어요. 같은 계정으로 로그인하면 새로 시작해요"
        }
}
