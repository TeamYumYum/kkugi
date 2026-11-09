package com.nyamnyam.feature.workout.ui.g

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun GWorkoutVolumeCard(
    totalVolumeKg: Long,
    modifier: Modifier = Modifier,
) {
    val value = stringResource(R.string.workout_volume_value, NumberFormat.getIntegerInstance(Locale.KOREA).format(totalVolumeKg))
    val description = stringResource(R.string.workout_volume_description, value)
    GCard(modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = description }) {
        Text(stringResource(R.string.workout_volume_label), style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold))
        Text(value, style = GTheme.typography.hero.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))
        Text(stringResource(R.string.workout_volume_hint), style = GTheme.typography.caption, color = GTheme.colors.muted)
    }
}
