package com.nyamnyam.feature.meal.data

import androidx.core.content.FileProvider

/**
 * 시스템 카메라가 촬영 사진을 앱 캐시의 `meal-photo/`에 쓰게 하는 provider(S15P31E101-252).
 * 경로는 매니페스트 meta-data의 `res/xml/meal_photo_paths.xml`에 있다. 다른 라이브러리의 FileProvider와 매니페스트에서 겹치지 않도록 하위 클래스로 따로 등록한다. 외부에 열지 않고(`exported=false`),
 * 카메라 앱에는 촬영 한 번에 그 파일 하나의 쓰기 허가만 넘어간다.
 */
class MealPhotoFileProvider : FileProvider()
