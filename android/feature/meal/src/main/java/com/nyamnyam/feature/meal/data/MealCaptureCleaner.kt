package com.nyamnyam.feature.meal.data

import android.content.Context
import com.nyamnyam.core.auth.MemberLocalDataCleaner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * 회원이 탈퇴할 때 남은 식사 촬영 임시 파일을 지운다(S15P31E101-286 설계 결정 5). 사진은 기기에 보관하지 않지만(ADR-0023),
 * 촬영 뒤 읽기 전에 앱이 끝나면 임시 파일이 남을 수 있다. 촬영 폴더 밖의 파일은 건드리지 않는다.
 * 사진 Repository를 거치지 않는 것은 Repository가 네트워크 바인딩에 닿아, 탈퇴 정리 묶음과 의존 순환이 생기지 않게 하려는 것이다.
 */
class MealCaptureCleaner
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : MemberLocalDataCleaner {
        override suspend fun clear(memberId: Long) {
            withContext(Dispatchers.IO) {
                File(context.cacheDir, DefaultMealPhotoRepository.CAPTURE_DIR).listFiles()?.forEach { it.delete() }
            }
        }
    }
