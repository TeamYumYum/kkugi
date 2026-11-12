package com.nyamnyam.designsystem.g

import com.nyamnyam.designsystem.R

/**
 * 뱃지 code마다 쓰는 그림(S15P31E101-636).
 *
 * 열쇠는 서버가 주는 `code`다. 표시명으로 고르면 서버가 이름을 다듬을 때 그림이 사라진다.
 * 여기에 없는 code는 부르는 쪽이 묶음 기본 메달로 떨어뜨린다. 그래서 서버가 새 뱃지를 더해도 화면이 비지 않는다.
 *
 * 리소스 이름을 문자열로 조립해 찾지 않는다. R8이 쓰이지 않는 리소스로 보고 지우기 때문이다.
 *
 * **[GAssets]와 떼어 둔다.** 그쪽은 키트가 시안에서 다시 만드는 파일이라, 같이 두면 재생성 때 이 표가 사라진다
 * (리뷰 F1). 그림을 더할 때는 파일을 `drawable-nodpi`에 `kkugi_g_badge_<code 소문자>.webp`로 넣고 여기에 한 줄을 적는다.
 */
object GBadgeAssets {
    val art: Map<String, Int> =
        mapOf(
            // 첫 기록
            "DIET_FIRST_RECORD" to R.drawable.kkugi_g_badge_diet_first_record,
            "WORKOUT_FIRST_RECORD" to R.drawable.kkugi_g_badge_workout_first_record,
            // 식단 스트릭. 씨앗에서 열매 가득한 나무로 자란다
            "DIET_STREAK_3_DAYS" to R.drawable.kkugi_g_badge_diet_streak_3_days,
            "DIET_STREAK_7_DAYS" to R.drawable.kkugi_g_badge_diet_streak_7_days,
            "DIET_STREAK_30_DAYS" to R.drawable.kkugi_g_badge_diet_streak_30_days,
            "DIET_STREAK_100_DAYS" to R.drawable.kkugi_g_badge_diet_streak_100_days,
            // 운동 스트릭. 깃털 하나에서 날아오르는 꾸기로 강해진다
            "WORKOUT_STREAK_1_WEEKS" to R.drawable.kkugi_g_badge_workout_streak_1_weeks,
            "WORKOUT_STREAK_4_WEEKS" to R.drawable.kkugi_g_badge_workout_streak_4_weeks,
            "WORKOUT_STREAK_12_WEEKS" to R.drawable.kkugi_g_badge_workout_streak_12_weeks,
            "WORKOUT_STREAK_26_WEEKS" to R.drawable.kkugi_g_badge_workout_streak_26_weeks,
            // 누적 볼륨. 기린에서 빌딩으로 커진다
            "WORKOUT_VOLUME_1000" to R.drawable.kkugi_g_badge_workout_volume_1000,
            "WORKOUT_VOLUME_5000" to R.drawable.kkugi_g_badge_workout_volume_5000,
            "WORKOUT_VOLUME_50000" to R.drawable.kkugi_g_badge_workout_volume_50000,
            "WORKOUT_VOLUME_500000" to R.drawable.kkugi_g_badge_workout_volume_500000,
            // 누적 단백질. 닭가슴살이 같은 재료로 격이 올라간다
            "DIET_PROTEIN_500" to R.drawable.kkugi_g_badge_diet_protein_500,
            "DIET_PROTEIN_3000" to R.drawable.kkugi_g_badge_diet_protein_3000,
            "DIET_PROTEIN_15000" to R.drawable.kkugi_g_badge_diet_protein_15000,
            "DIET_PROTEIN_50000" to R.drawable.kkugi_g_badge_diet_protein_50000,
        )

    /** 아직 받지 못한 뱃지. code와 상관없이 이것 하나를 쓴다 */
    val locked: Int = R.drawable.kkugi_g_badge_locked
}
