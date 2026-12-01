package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CoralUrgent
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

private data class NormalizedStroke(
    val color: Color,
    val widthRatio: Float,
    val points: List<Offset>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenshotAnnotatorDialog(
    sourceUri: Uri,
    onDismiss: () -> Unit,
    onSaved: (Uri) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(sourceUri) { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val palette = remember {
        listOf(
            CoralUrgent to "Bug Red",
            AmberWarn to "Warning Amber",
            ElectricCyan to "Callout Cyan",
            EmeraldSync to "Pass Green"
        )
    }
    var selectedColor by remember { mutableStateOf(CoralUrgent) }
    var strokeWidthRatio by remember { mutableFloatStateOf(0.011f) }

    val completedStrokes = remember(sourceUri) { mutableStateListOf<NormalizedStroke>() }
    val activePoints = remember(sourceUri) { mutableStateListOf<Offset>() }

    LaunchedEffect(sourceUri) {
        loadError = null
        sourceBitmap = withContext(Dispatchers.IO) {
            runCatching { decodeScaledBitmap(context, sourceUri, maxEdgePx = 1440) }
                .onFailure { loadError = it.localizedMessage ?: "Unable to open selected image" }
                .getOrNull()
        }
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("screenshot_annotator_dialog"),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Annotate Screenshot",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Draw directly over bugs or UI glitches",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { if (!saving) onDismiss() },
                            modifier = Modifier.testTag("annotator_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancel annotation"
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                if (completedStrokes.isNotEmpty()) {
                                    completedStrokes.removeAt(completedStrokes.lastIndex)
                                }
                            },
                            enabled = completedStrokes.isNotEmpty() && !saving,
                            modifier = Modifier.testTag("annotator_undo_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = "Undo last stroke"
                            )
                        }
                        IconButton(
                            onClick = {
                                completedStrokes.clear()
                                activePoints.clear()
                            },
                            enabled = completedStrokes.isNotEmpty() && !saving,
                            modifier = Modifier.testTag("annotator_clear_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Clear all annotations"
                            )
                        }
                    }
                )
            },
            bottomBar = {
                Surface(
                    tonalElevation = 4.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Pen Colors
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                palette.forEach { (color, label) ->
                                    val isSelected = selectedColor == color
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                            .border(
                                                width = if (isSelected) 3.dp else 1.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.onSurface
                                                else MaterialTheme.colorScheme.outlineVariant,
                                                shape = CircleShape
                                            )
                                            .clickable { selectedColor = color }
                                            .testTag("annotator_color_${label.lowercase().replace(' ', '_')}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = label,
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Brush Size Chips
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    0.006f to "Thin",
                                    0.011f to "Med",
                                    0.019f to "Bold"
                                ).forEach { (ratio, label) ->
                                    FilterChip(
                                        selected = strokeWidthRatio == ratio,
                                        onClick = { strokeWidthRatio = ratio },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val bmp = sourceBitmap ?: return@Button
                                saving = true
                                scope.launch {
                                    val savedUri = withContext(Dispatchers.IO) {
                                        renderAnnotatedPng(context, bmp, completedStrokes.toList())
                                    }
                                    saving = false
                                    if (savedUri != null) {
                                        onSaved(savedUri)
                                    } else {
                                        loadError = "Failed to export annotated screenshot."
                                    }
                                }
                            },
                            enabled = sourceBitmap != null && !saving,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("annotator_save_btn")
                        ) {
                            if (saving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Saving Annotated PNG...")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Brush,
                                    contentDescription = "Save annotated screenshot",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Save & Attach (${completedStrokes.size} mark${if (completedStrokes.size == 1) "" else "s"})")
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                val bmp = sourceBitmap
                when {
                    loadError != null -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = loadError ?: "Unable to load screenshot",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }

                    bmp == null -> {
                        CircularProgressIndicator()
                    }

                    else -> {
                        val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                        val aspect = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
                            .coerceIn(0.35f, 2.8f)

                        val canvasModifier = if (maxWidth / maxHeight > aspect) {
                            Modifier
                                .fillMaxSize()
                                .aspectRatio(aspect, matchHeightConstraintsFirst = true)
                        } else {
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(aspect)
                        }

                        Box(
                            modifier = canvasModifier
                                .clip(RoundedCornerShape(14.dp))
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(14.dp)
                                )
                        ) {
                            Image(
                                bitmap = imageBitmap,
                                contentDescription = "Screenshot to annotate",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )

                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("annotator_canvas")
                                    .pointerInput(selectedColor, strokeWidthRatio) {
                                        detectDragGestures(
                                            onDragStart = { startOffset ->
                                                val nx = (startOffset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                                val ny = (startOffset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                                activePoints.clear()
                                                activePoints.add(Offset(nx, ny))
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                val pos = change.position
                                                val nx = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                                val ny = (pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                                activePoints.add(Offset(nx, ny))
                                            },
                                            onDragEnd = {
                                                if (activePoints.isNotEmpty()) {
                                                    completedStrokes.add(
                                                        NormalizedStroke(
                                                            color = selectedColor,
                                                            widthRatio = strokeWidthRatio,
                                                            points = activePoints.toList()
                                                        )
                                                    )
                                                    activePoints.clear()
                                                }
                                            },
                                            onDragCancel = {
                                                activePoints.clear()
                                            }
                                        )
                                    }
                            ) {
                                val minDim = minOf(size.width, size.height)
                                val allStrokes = if (activePoints.isNotEmpty()) {
                                    completedStrokes + NormalizedStroke(
                                        color = selectedColor,
                                        widthRatio = strokeWidthRatio,
                                        points = activePoints.toList()
                                    )
                                } else {
                                    completedStrokes
                                }

                                allStrokes.forEach { stroke ->
                                    val strokePx = (minDim * stroke.widthRatio).coerceAtLeast(3f)
                                    if (stroke.points.size == 1) {
                                        val p = stroke.points.first()
                                        drawCircle(
                                            color = stroke.color,
                                            radius = strokePx / 2f,
                                            center = Offset(p.x * size.width, p.y * size.height)
                                        )
                                    } else if (stroke.points.size > 1) {
                                        val path = Path().apply {
                                            val first = stroke.points.first()
                                            moveTo(first.x * size.width, first.y * size.height)
                                            for (i in 1 until stroke.points.size) {
                                                val pt = stroke.points[i]
                                                lineTo(pt.x * size.width, pt.y * size.height)
                                            }
                                        }
                                        drawPath(
                                            path = path,
                                            color = stroke.color,
                                            style = Stroke(
                                                width = strokePx,
                                                cap = StrokeCap.Round,
                                                join = StrokeJoin.Round
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun decodeScaledBitmap(context: Context, uri: Uri, maxEdgePx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    val longest = max(bounds.outWidth, bounds.outHeight)
    while (longest / sampleSize > maxEdgePx) {
        sampleSize *= 2
    }

    val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, decodeOpts)
    }
}

private fun renderAnnotatedPng(
    context: Context,
    source: Bitmap,
    strokes: List<NormalizedStroke>
): Uri? {
    return runCatching {
        val mutable = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = android.graphics.Canvas(mutable)
        val width = mutable.width.toFloat()
        val height = mutable.height.toFloat()
        val minDim = minOf(width, height)

        strokes.forEach { stroke ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = stroke.color.toArgb()
                style = Paint.Style.STROKE
                strokeWidth = (minDim * stroke.widthRatio).coerceAtLeast(4f)
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            if (stroke.points.size == 1) {
                paint.style = Paint.Style.FILL
                val p = stroke.points.first()
                canvas.drawCircle(p.x * width, p.y * height, paint.strokeWidth / 2f, paint)
            } else if (stroke.points.size > 1) {
                val path = AndroidPath().apply {
                    val first = stroke.points.first()
                    moveTo(first.x * width, first.y * height)
                    for (i in 1 until stroke.points.size) {
                        val pt = stroke.points[i]
                        lineTo(pt.x * width, pt.y * height)
                    }
                }
                canvas.drawPath(path, paint)
            }
        }

        val outFile = File(context.cacheDir, "qa_annotated_${System.currentTimeMillis()}.png")
        FileOutputStream(outFile).use { fos ->
            mutable.compress(Bitmap.CompressFormat.PNG, 92, fos)
        }
        Uri.fromFile(outFile)
    }.getOrNull()
}
