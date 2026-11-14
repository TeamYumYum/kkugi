package com.nyamnyam.feature.meal.ui

import androidx.compose.ui.unit.dp

/**
 * meal 화면 본문(`.bd`)의 위 여백. 시스템 바 여백은 앱 루트와 화면 등록(`NyamNavHost.screen`)이 이미 뺀 뒤라 여기서 더하지 않는다.
 * 시안은 높이 40인 상태 표시줄 아래에 6을 두어 상태 표시줄 글자와 첫 줄 사이가 약 16 벌어진다.
 * 안드로이드 상태 표시줄은 그보다 낮아 6만 두면 위가 좁아 보이므로 12로 맞춘다.
 */
internal val MEAL_BODY_TOP = 12.dp
