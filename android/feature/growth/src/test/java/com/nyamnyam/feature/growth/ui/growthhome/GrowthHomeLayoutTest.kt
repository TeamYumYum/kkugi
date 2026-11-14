package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 블럭 길 높이와 꾸기 크기 계산(플랜 S15P31E101-260 T1~T5).
 * 그리는 코드와 떼어 둔 순수 함수라 Robolectric 없이 검사한다.
 */
class GrowthHomeLayoutTest {
    @Test
    fun pathHeightFollowsAvailableHeight() {
        val shortPath = blockPathHeight(700.dp, 320.dp)
        val tallPath = blockPathHeight(900.dp, 320.dp)
        assertEquals(380.dp, shortPath)
        assertEquals(580.dp, tallPath)
        assertTrue(kkugiWidth(tallPath) > kkugiWidth(shortPath))
    }

    // T1. 블럭 길은 본문에서 다른 요소가 쓰고 남은 높이를 모두 쓴다(설계 결정 1)
    @Test
    fun pathFillsRemainingHeight() {
        assertEquals(380.dp, blockPathHeight(viewport = 700.dp, others = 320.dp))
    }

    // T2. 작은 폰이라 남는 높이가 모자라면 최소 높이까지만 줄이고 그 아래로는 줄이지 않는다
    @Test
    fun pathKeepsMinimumHeight() {
        assertEquals(MIN_PATH_HEIGHT, blockPathHeight(viewport = 640.dp, others = 500.dp))
    }

    // T3. 아래 요소를 아직 재지 못한 첫 프레임은 최소 높이로 그린다. 뷰포트를 그대로 쓰면 다음 프레임에 크게 줄어 보인다
    @Test
    fun pathStartsAtMinimumBeforeMeasure() {
        assertEquals(MIN_PATH_HEIGHT, blockPathHeight(viewport = 700.dp, others = null))
    }

    // T4. 꾸기는 블럭 길이 길어질수록 커지고 상한에서 멈춘다(설계 결정 2)
    @Test
    fun kkugiGrowsWithPathAndStopsAtCap() {
        assertEquals(MIN_KKUGI_WIDTH, kkugiWidth(MIN_PATH_HEIGHT))
        assertEquals(112.5f, kkugiWidth(400.dp).value, 0.01f)
        assertEquals(MAX_KKUGI_WIDTH, kkugiWidth(900.dp))
        assertEquals(MIN_KKUGI_WIDTH.value * 270f / 247f, kkugiHeight(MIN_KKUGI_WIDTH).value, 0.01f)
    }

    // 플랜 S15P31E101-260 T26(리뷰 F2). 오류 안내가 사라지면 그 높이를 빼지 않는다
    @Test
    fun pathIgnoresCalloutHeightAfterErrorClears() {
        val viewport = 900.dp
        val below = 400.dp
        val callout = 40.dp

        // 안내가 떠 있는 동안에는 그 높이까지 뺀다
        assertEquals(460.dp, blockPathHeight(viewport = viewport, others = below + callout))
        // 안내가 사라지면 아래 요소 높이만 뺀다
        assertEquals(500.dp, blockPathHeight(viewport = viewport, others = below))
    }

    // T5. 물결의 가운데 높이는 블럭 길 높이에 비례한다. 고정이면 길을 키울수록 아래쪽 민트색만 비어 보인다(설계 결정 3)
    @Test
    fun waveBaseFollowsPathHeight() {
        assertEquals(168.2f, waveBase(290.dp).value, 0.01f)
        assertEquals(290f, waveBase(500.dp).value, 0.01f)
        assertTrue(waveBase(900.dp) < 900.dp)
    }

    // 정원 시안: 윗면 가운데를 장면 높이의 약 66%에 둔다
    @Test
    fun sceneWaveBaseFollowsDesignRatio() {
        val scene = 354.dp
        val base = sceneWaveBase(scene, topInset = 64.dp, faceHeight = 30.dp, kkugiAboveTop = 91.dp, amplitude = 20.dp)
        assertEquals(268f / 404f, (base + 15.dp) / scene, 0.005f)
    }

    // 장면이 낮아도 물결 꼭대기에 선 꾸기 머리가 상태 표시줄과 제목 아래에 있다
    @Test
    fun sceneWaveBaseKeepsKkugiBelowTitle() {
        val topInset = 100.dp
        val kkugiAboveTop = 120.dp
        val base = sceneWaveBase(300.dp, topInset, faceHeight = 30.dp, kkugiAboveTop = kkugiAboveTop, amplitude = 20.dp)
        assertTrue(base - 20.dp - kkugiAboveTop >= topInset)
    }
}
