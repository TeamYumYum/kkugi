package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// 블럭 길 높이와 꾸기 크기를 정하는 계산(플랜 S15P31E101-260 설계 결정 1·2·3).
// 성장 탭 본문은 세로로 스크롤하는 Column이라 weight로 남은 높이를 채울 수 없다. 그래서 본문 높이와 블럭 길 아래 요소들의
// 높이를 받아 여기서 블럭 길 높이를 직접 계산한다. 그리는 코드와 떼어 두어야 값을 테스트할 수 있어서 @Composable이 아닌 함수로 둔다.

/** 블럭 길이 줄어들 수 있는 한계. 작은 폰에서 블럭과 날짜와 꾸기가 겹치지 않는 최소값이다(계획판 시안과 같은 값) */
internal val MIN_PATH_HEIGHT = 290.dp

/** 꾸기 너비의 최소·최대와, 블럭 길이 1dp 높아질 때 꾸기가 커지는 정도 */
internal val MIN_KKUGI_WIDTH = 96.dp
internal val MAX_KKUGI_WIDTH = 132.dp
private const val KKUGI_GROWTH_PER_DP = 0.15f

/** 움직이는 꾸기 원본 그림의 가로세로 비(247 × 270) */
private const val KKUGI_ASPECT = 270f / 247f

/** 블럭 물결의 가운데 높이가 블럭 길 높이에서 차지하는 비율. 고정값으로 두면 길이 길어질수록 아래가 비어 보인다 */
private const val WAVE_BASE_FRACTION = 0.58f

/**
 * 블럭 길 높이. 본문에서 블럭 길 말고 다른 요소가 쓰는 높이를 빼고 남은 만큼 쓰되 [MIN_PATH_HEIGHT] 아래로는 줄이지 않는다.
 *
 * @param viewport 앱바를 뺀 본문 영역의 높이
 * @param others 블럭 길을 뺀 나머지 요소(아래 시트와 탭 바 자리)의 높이 합. 아직 재지 못했으면 null이다
 * @param minimum 줄어들 수 있는 한계. 제목을 장면 위에 얹으면 제목 높이만큼 더한다
 */
internal fun blockPathHeight(
    viewport: Dp,
    others: Dp?,
    minimum: Dp = MIN_PATH_HEIGHT,
): Dp = if (others == null) minimum else maxOf(minimum, viewport - others)

/** 블럭 길 높이에 맞춘 꾸기 너비. 길이 길수록 커지고 [MAX_KKUGI_WIDTH]에서 멈춘다 */
internal fun kkugiWidth(pathHeight: Dp): Dp {
    if (pathHeight <= MIN_PATH_HEIGHT) return MIN_KKUGI_WIDTH
    val grown = MIN_KKUGI_WIDTH + (pathHeight - MIN_PATH_HEIGHT) * KKUGI_GROWTH_PER_DP
    return minOf(MAX_KKUGI_WIDTH, grown)
}

/** 꾸기 높이. 그림이 찌그러지지 않게 너비에서 비율로 구한다 */
internal fun kkugiHeight(width: Dp): Dp = width * KKUGI_ASPECT

/** 블럭 물결의 가운데 높이. 블럭 길이 높아지면 블럭도 같이 내려와 아래쪽 민트색이 비지 않게 한다 */
internal fun waveBase(pathHeight: Dp): Dp = pathHeight * WAVE_BASE_FRACTION

/** 시안에서 블럭 윗면 가운데가 장면 높이에서 차지하는 비율(404 중 268). 상태 표시줄과 제목까지 장면에 넣은 뒤의 기준이다 */
private const val SCENE_FACE_FRACTION = 268f / 404f

/**
 * 제목과 상태 표시줄 뒤까지 깔린 장면에서 블럭 물결의 가운데 높이(블럭 윗면 위쪽 기준).
 * 윗면 가운데를 시안처럼 장면 높이의 약 66%에 둔다. 다만 물결이 가장 높을 때도 꾸기 머리가 [topInset](상태 표시줄과 제목)
 * 아래에 오도록 하한을 둔다. 꾸기가 제목 글자를 가리면 안 되기 때문이다.
 *
 * @param faceHeight 블럭 윗면 높이
 * @param kkugiAboveTop 블럭 윗면 위쪽에서 꾸기 머리까지의 높이(꾸기 높이 - 발이 윗면에 파묻히는 깊이)
 * @param amplitude 물결 높이
 */
internal fun sceneWaveBase(
    sceneHeight: Dp,
    topInset: Dp,
    faceHeight: Dp,
    kkugiAboveTop: Dp,
    amplitude: Dp,
): Dp = maxOf(sceneHeight * SCENE_FACE_FRACTION - faceHeight / 2, topInset + kkugiAboveTop + amplitude)
