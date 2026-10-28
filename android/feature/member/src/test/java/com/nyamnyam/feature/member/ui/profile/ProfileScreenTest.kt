package com.nyamnyam.feature.member.ui.profile

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 플랜 S15P31E101-334 T1. 프로필 수정 화면을 Robolectric으로 그려 신체 정보에 키만 남았는지 확인한다. */
@RunWith(RobolectricTestRunner::class)
class ProfileScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    // T1. 키 입력칸은 있고, 몸무게 칸과 체중 변경 버튼, 시작 체중 안내는 없다
    @Test
    fun showsHeightWithoutWeight() {
        composeRule.setContent {
            KkugiTheme {
                ProfileScreen(
                    uiState =
                        ProfileUiState(
                            status = ProfileStatus.READY,
                            form =
                                ProfileForm(
                                    nickname = "지현",
                                    healthGoal = HealthGoal.LOSE,
                                    gender = Gender.FEMALE,
                                    birthDate = "19980314",
                                    height = "163",
                                    activityLevel = ActivityLevel.MODERATE,
                                ),
                        ),
                    actions = ProfileActions(),
                )
            }
        }

        composeRule.onAllNodesWithText("키").assertCountEquals(1)
        composeRule.onAllNodesWithText("시작 체중", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("체중 변경").assertCountEquals(0)
        composeRule.onAllNodesWithText("몸무게", substring = true).assertCountEquals(0)
    }
}
