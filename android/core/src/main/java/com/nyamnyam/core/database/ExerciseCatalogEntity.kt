package com.nyamnyam.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 서버 운동 카탈로그의 폰 읽기 사본 한 행(REQ-WORKOUT-04·20, D31~D35). 텍스트만 보관한다.
 * enum 4개는 계약(`ExerciseResponse`)의 값 이름 그대로다.
 *
 * @property sortOrder 조건 없이 받은 전체 목록에서의 위치. 서버 정렬(MySQL 한국어 이름순)을 그대로 쓰려고 보관한다
 */
@Entity(tableName = "exercise_catalog")
data class ExerciseCatalogEntity(
    @PrimaryKey val id: Long,
    val nameKo: String,
    val nameEn: String,
    val bodyPart: String,
    val equipment: String,
    val recordType: String,
    val weightType: String,
    val sortOrder: Int,
)
