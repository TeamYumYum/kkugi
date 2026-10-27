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
 * @param others 블럭 길을 뺀 나머지 요소(숫자 카드, 캡션, 새 소식, 뱃지 줄)의 높이 합. 아직 재지 못했으면 null이다
 */
internal fun blockPathHeight(
    viewport: Dp,
    others: Dp?,
): Dp = if (others == null) MIN_PATH_HEIGHT else maxOf(MIN_PATH_HEIGHT, viewport - others)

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
