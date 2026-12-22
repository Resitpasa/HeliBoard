// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.heatmap.KeyShiftSuggestion
import helium314.keyboard.latin.utils.heatmap.TouchHeatmapData
import helium314.keyboard.latin.utils.heatmap.TouchHeatmapLogic
import helium314.keyboard.latin.utils.heatmap.TouchHeatmapStore
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun HeatmapManageDialog(
    onDismissRequest: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf(TouchHeatmapData()) }
    var suggestions by remember { mutableStateOf<List<KeyShiftSuggestion>>(emptyList()) }
    var canUndo by remember { mutableStateOf(TouchHeatmapStore.hasUndoState(ctx)) }
    var layoutVersion by remember { mutableIntStateOf(TouchHeatmapStore.currentLayoutVersion(ctx)) }
    var loading by remember { mutableStateOf(true) }

    suspend fun reload() {
        loading = true
        val loaded = TouchHeatmapStore.load(ctx)
        data = loaded
        suggestions = TouchHeatmapLogic.buildSuggestions(loaded, minSamples = 20)
        canUndo = TouchHeatmapStore.hasUndoState(ctx)
        layoutVersion = TouchHeatmapStore.currentLayoutVersion(ctx)
        loading = false
    }

    LaunchedEffect(Unit) { reload() }

    val totalSamples = remember(data) { data.keys.values.sumOf { it.total } }
    val wrongNeighbors = remember(data) { TouchHeatmapLogic.topWrongNeighbors(data, limit = 6) }
    val privacyPaused = remember { TouchHeatmapStore.isPrivacyPaused(ctx) }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(R.string.heatmap_manage_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (privacyPaused) {
                    Text(
                        text = stringResource(R.string.heatmap_privacy_paused),
                        color = MaterialTheme.colorScheme.tertiary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    text = stringResource(R.string.heatmap_stats_summary, totalSamples, data.keys.size, layoutVersion),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (loading) {
                    Text(stringResource(R.string.heatmap_loading))
                } else if (totalSamples == 0) {
                    Text(stringResource(R.string.heatmap_no_data))
                } else {
                    Text(
                        text = stringResource(R.string.heatmap_preview_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    HeatmapPreviewCanvas(suggestions = suggestions, data = data)
                    if (suggestions.isEmpty()) {
                        Text(
                            text = stringResource(R.string.heatmap_no_suggestions),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        suggestions.take(8).forEach { s ->
                            val dxPct = (s.dx * 100f).roundToInt()
                            val dyPct = (s.dy * 100f).roundToInt()
                            Text(
                                text = "${s.key}: dx ${if (dxPct >= 0) "+" else ""}$dxPct%, dy ${if (dyPct >= 0) "+" else ""}$dyPct% (${s.sampleCount})",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    if (wrongNeighbors.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.heatmap_wrong_neighbors_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        wrongNeighbors.forEach { (intended, actual, count) ->
                            Text(
                                text = "$intended → $actual ($count)",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                if (TouchHeatmapStore.undoLastSuggestion(ctx)) {
                                    Toast.makeText(ctx, ctx.getString(R.string.heatmap_undone), Toast.LENGTH_SHORT).show()
                                }
                                reload()
                            }
                        },
                        enabled = canUndo,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.heatmap_undo_title))
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                TouchHeatmapStore.clear(ctx)
                                Toast.makeText(ctx, ctx.getString(R.string.heatmap_cleared), Toast.LENGTH_SHORT).show()
                                reload()
                            }
                        },
                        enabled = totalSamples > 0,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.heatmap_clear_title))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val shiftMap = suggestions.associate { it.key to (it.dx to it.dy) }
                    scope.launch {
                        if (TouchHeatmapStore.applySuggestion(ctx, shiftMap)) {
                            Toast.makeText(ctx, ctx.getString(R.string.heatmap_applied), Toast.LENGTH_SHORT).show()
                        }
                        reload()
                    }
                },
                enabled = suggestions.isNotEmpty(),
            ) {
                Text(stringResource(R.string.heatmap_apply_title))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun HeatmapPreviewCanvas(
    suggestions: List<KeyShiftSuggestion>,
    data: TouchHeatmapData,
) {
    val surfaceColor = MaterialTheme.colorScheme.surfaceVariant
    val dotColor = MaterialTheme.colorScheme.primary
    val shiftedColor = MaterialTheme.colorScheme.tertiary
    val sampleColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .background(surfaceColor, RoundedCornerShape(8.dp))
            .padding(8.dp)
    ) {
        val w = size.width
        val h = size.height
        data.keys.values.forEach { entry ->
            entry.samples.takeLast(30).forEach { p ->
                drawCircle(
                    color = sampleColor,
                    radius = 4f,
                    center = Offset(p.x * w, p.y * h),
                )
            }
        }
        suggestions.forEach { s ->
            val from = Offset(s.baseCenterX * w, s.baseCenterY * h)
            val to = Offset(s.suggestedCenterX * w, s.suggestedCenterY * h)
            drawLine(color = Color.White.copy(alpha = 0.8f), start = from, end = to, strokeWidth = 2.5f)
            drawCircle(color = dotColor, radius = 5f, center = from)
            drawCircle(color = shiftedColor, radius = 6f, center = to)
        }
    }
}
