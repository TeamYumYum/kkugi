package com.nyamnyam.feature.meal.data

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.ExifInterface

/**
 * EXIF 방향 값(1~8)을 반영해 사진을 정방향으로 세운다. 뒤집힌 방향(2·4·5·7)도 다룬다.
 * 서버가 탐지 상자를 같은 정방향 기준으로 주므로, 미리보기가 이 기준과 달라지면 상자가 엉뚱한 곳에 그려진다(S15P31E101-661).
 * 방향이 정상이거나 모르는 값이면 같은 비트맵을 돌려준다.
 */
internal fun Bitmap.orientedBy(orientation: Int): Bitmap {
    val matrix = orientationMatrix(orientation) ?: return this
    val oriented = Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
    if (oriented !== this) recycle()
    return oriented
}

private fun orientationMatrix(orientation: Int): Matrix? {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
            matrix.postRotate(180f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(-90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(-90f)
        else -> return null
    }
    return matrix
}
