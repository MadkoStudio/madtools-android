package id.madko.madtools.ui.screens.workspace

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import id.madko.madtools.R
import id.madko.madtools.engine.ImageExportFormat
import id.madko.madtools.engine.LayoutMode
import id.madko.madtools.engine.PageNumberAlignment
import id.madko.madtools.engine.PdfFontFamily
import id.madko.madtools.engine.PdfToExcelMode
import id.madko.madtools.engine.PdfToWordMode
import id.madko.madtools.engine.PaperSize
import id.madko.madtools.engine.SignPageScope
import id.madko.madtools.engine.TextLineEdit
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.engine.WatermarkMode
import id.madko.madtools.model.ToolCatalog
import id.madko.madtools.model.ToolId
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt

fun toolHasFormSheet(toolId: ToolId): Boolean = toolId in setOf(
    ToolId.SIGN_PDF,
    ToolId.WATERMARK_PDF,
    ToolId.REDACT_PDF,
    ToolId.FILL_FORM,
    ToolId.CREATE_FORM,
    ToolId.EDIT_TEXT,
    ToolId.EDIT_METADATA,
    ToolId.PROTECT_PDF,
    ToolId.UNLOCK_PDF,
    ToolId.PAGE_NUMBERS,
    ToolId.PAGE_LAYOUT,
    ToolId.PDF_TO_IMAGES,
    ToolId.EXTRACT_IMAGES,
    ToolId.PDF_TO_WORD,
    ToolId.PDF_TO_EXCEL,
    ToolId.WEB_TO_PDF
)

fun toolMissingRequiredInput(toolId: ToolId, options: ToolOptions): Boolean = when (toolId) {
    ToolId.PROTECT_PDF, ToolId.UNLOCK_PDF -> options.password.isBlank()
    ToolId.EDIT_TEXT -> options.textEdits.isEmpty() && options.findText.isBlank()
    else -> false
}

private data class SignaturePoint(
    val offset: Offset,
    val widthFactor: Float = 1f,
    val tiltAngleRad: Float = 0f,
    val tiltRatio: Float = 0f,
    val alpha: Float = 1f
)

private fun computeSignaturePoint(
    x: Float,
    y: Float,
    pressure: Float,
    tiltRad: Float,
    orientationRad: Float,
    isStylus: Boolean,
    prevOffset: Offset?,
    dtMs: Long,
    prevWidthFactor: Float
): SignaturePoint {
    val safeDt = dtMs.coerceAtLeast(1L).toFloat()
    return if (isStylus) {
        val tiltRatio = (tiltRad / (PI.toFloat() / 2f)).coerceIn(0f, 1f)
        val pressureFactor = 0.45f + pressure.coerceIn(0f, 1.5f) * 0.85f
        val tiltFactor = 1f + tiltRatio * 1.15f
        val rawWidth = (pressureFactor * tiltFactor).coerceIn(0.4f, 2.6f)
        val width = prevWidthFactor + (rawWidth - prevWidthFactor) * 0.45f
        val alpha = if (tiltRatio > 0.5f) {
            (1f - (tiltRatio - 0.5f) * 0.28f).coerceIn(0.84f, 1f)
        } else {
            1f
        }
        SignaturePoint(
            offset = Offset(x, y),
            widthFactor = width,
            tiltAngleRad = orientationRad,
            tiltRatio = tiltRatio,
            alpha = alpha
        )
    } else {
        // Finger fallback: subtle velocity-based width taper for natural ink feel
        val speedPxPerMs = if (prevOffset != null) {
            hypot(x - prevOffset.x, y - prevOffset.y) / safeDt
        } else {
            0f
        }
        val targetWidth = (1.12f - (speedPxPerMs * 0.18f)).coerceIn(0.68f, 1.15f)
        val width = prevWidthFactor + (targetWidth - prevWidthFactor) * 0.35f
        SignaturePoint(
            offset = Offset(x, y),
            widthFactor = width
        )
    }
}

private class SignaturePadView(context: Context) : View(context) {
    private val strokes = mutableListOf<List<SignaturePoint>>()
    private var activeStroke = mutableListOf<SignaturePoint>()
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var stabilizedPoint = Offset.Zero
    private var lastEventTimeMs = 0L
    private var lastWidthFactor = 1f

    private var strokeColorArgb: Int = android.graphics.Color.parseColor("#111827")
    private var strokeWidthPx: Float = 6f
    private var stabilization: Float = 0.55f
    private var lastClearVersion: Int = 0
    private var lastStyleKey: Pair<Int, Float>? = null

    var onStrokeCommitted: ((Bitmap?) -> Unit)? = null
    var onHasStrokesChanged: ((Boolean) -> Unit)? = null

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    fun updateStyle(colorArgb: Int, widthPx: Float, stabilizationValue: Float, clearVersion: Int) {
        stabilization = stabilizationValue
        if (clearVersion != lastClearVersion) {
            lastClearVersion = clearVersion
            strokes.clear()
            activeStroke.clear()
            activePointerId = MotionEvent.INVALID_POINTER_ID
            onHasStrokesChanged?.invoke(false)
            invalidate()
        }
        val newStyle = colorArgb to widthPx
        val prevStyle = lastStyleKey
        strokeColorArgb = colorArgb
        strokeWidthPx = widthPx
        lastStyleKey = newStyle
        if (prevStyle != null && prevStyle != newStyle) {
            invalidate()
            if (strokes.isNotEmpty()) {
                onStrokeCommitted?.invoke(renderBitmap())
            }
        }
    }

    override fun onDraw(canvas: AndroidCanvas) {
        super.onDraw(canvas)
        drawStrokesOn(canvas, strokes)
        if (activeStroke.isNotEmpty()) {
            drawSingleStroke(canvas, activeStroke)
        }
    }

    private fun drawStrokesOn(canvas: AndroidCanvas, list: List<List<SignaturePoint>>) {
        list.forEach { drawSingleStroke(canvas, it) }
    }

    private fun drawSingleStroke(canvas: AndroidCanvas, pts: List<SignaturePoint>) {
        if (pts.isEmpty()) return
        if (pts.size == 1) {
            val pt = pts.first()
            val baseRadius = (strokeWidthPx * pt.widthFactor) / 2f
            dotPaint.color = strokeColorArgb
            dotPaint.alpha = (pt.alpha * 255f).roundToInt().coerceIn(0, 255)
            if (pt.tiltRatio > 0.12f) {
                val rx = baseRadius * (1f + pt.tiltRatio * 0.85f)
                val ry = baseRadius * 0.82f
                canvas.save()
                canvas.rotate(Math.toDegrees(pt.tiltAngleRad.toDouble()).toFloat(), pt.offset.x, pt.offset.y)
                canvas.drawOval(
                    pt.offset.x - rx,
                    pt.offset.y - ry,
                    pt.offset.x + rx,
                    pt.offset.y + ry,
                    dotPaint
                )
                canvas.restore()
            } else {
                canvas.drawCircle(pt.offset.x, pt.offset.y, baseRadius, dotPaint)
            }
        } else if (pts.size == 2) {
            val a = pts[0]
            val b = pts[1]
            val segFactor = (a.widthFactor + b.widthFactor) / 2f
            val segAlpha = (a.alpha + b.alpha) / 2f
            linePaint.strokeWidth = (strokeWidthPx * segFactor).coerceAtLeast(1f)
            linePaint.color = strokeColorArgb
            linePaint.alpha = (segAlpha * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawLine(a.offset.x, a.offset.y, b.offset.x, b.offset.y, linePaint)
        } else {
            // Smooth quadratic Bezier subdivision with interpolated width & alpha
            val steps = 4
            var prevX = pts[0].offset.x
            var prevY = pts[0].offset.y
            var prevW = pts[0].widthFactor
            var prevA = pts[0].alpha
            for (i in 1 until pts.size - 1) {
                val p1 = pts[i]
                val p2 = pts[i + 1]
                val endX = (p1.offset.x + p2.offset.x) / 2f
                val endY = (p1.offset.y + p2.offset.y) / 2f
                val endW = (p1.widthFactor + p2.widthFactor) / 2f
                val endA = (p1.alpha + p2.alpha) / 2f
                val startX = prevX
                val startY = prevY
                val startW = prevW
                val startA = prevA
                for (s in 1..steps) {
                    val t = s.toFloat() / steps
                    val inv = 1f - t
                    val x = inv * inv * startX + 2f * inv * t * p1.offset.x + t * t * endX
                    val y = inv * inv * startY + 2f * inv * t * p1.offset.y + t * t * endY
                    val w = startW + (endW - startW) * t
                    val a = startA + (endA - startA) * t
                    linePaint.strokeWidth = (strokeWidthPx * ((prevW + w) / 2f)).coerceAtLeast(1f)
                    linePaint.color = strokeColorArgb
                    linePaint.alpha = (((prevA + a) / 2f) * 255f).roundToInt().coerceIn(0, 255)
                    canvas.drawLine(prevX, prevY, x, y, linePaint)
                    prevX = x
                    prevY = y
                    prevW = w
                    prevA = a
                }
            }
            val last = pts.last()
            linePaint.strokeWidth = (strokeWidthPx * ((prevW + last.widthFactor) / 2f)).coerceAtLeast(1f)
            linePaint.color = strokeColorArgb
            linePaint.alpha = (((prevA + last.alpha) / 2f) * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawLine(prevX, prevY, last.offset.x, last.offset.y, linePaint)
        }
    }

    fun renderBitmap(): Bitmap? {
        val allPts = strokes.flatten()
        if (allPts.isEmpty()) return null
        val maxFactor = allPts.maxOfOrNull { it.widthFactor } ?: 1f
        val strokePad = (strokeWidthPx * maxFactor / 2f) + 8f
        val maxW = width.toFloat().coerceAtLeast(1f)
        val maxH = height.toFloat().coerceAtLeast(1f)
        val minX = (allPts.minOf { it.offset.x } - strokePad).coerceAtLeast(0f)
        val minY = (allPts.minOf { it.offset.y } - strokePad).coerceAtLeast(0f)
        val maxX = (allPts.maxOf { it.offset.x } + strokePad).coerceAtMost(maxW)
        val maxY = (allPts.maxOf { it.offset.y } + strokePad).coerceAtMost(maxH)
        val w = (maxX - minX).toInt().coerceAtLeast(24)
        val h = (maxY - minY).toInt().coerceAtLeast(24)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.TRANSPARENT)
        val canvas = AndroidCanvas(bmp)
        canvas.translate(-minX, -minY)
        drawStrokesOn(canvas, strokes)
        return bmp
    }

    private var lastSampleTimeMs = 0L

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Time-independent exponential smoothing constant (ms): 0% -> 0ms (raw), 55% -> ~36ms, 100% -> 120ms
        val tauMs = stabilization * stabilization * 120f
        val minDistSq = (1.5f + stabilization * 5f).let { it * it }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val idx = event.actionIndex
                activePointerId = event.getPointerId(idx)
                val isStylus = event.getToolType(idx) == MotionEvent.TOOL_TYPE_STYLUS
                val pt = computeSignaturePoint(
                    x = event.getX(idx),
                    y = event.getY(idx),
                    pressure = event.getPressure(idx),
                    tiltRad = event.getAxisValue(MotionEvent.AXIS_TILT, idx),
                    orientationRad = event.getAxisValue(MotionEvent.AXIS_ORIENTATION, idx),
                    isStylus = isStylus,
                    prevOffset = null,
                    dtMs = 16L,
                    prevWidthFactor = 1f
                )
                stabilizedPoint = pt.offset
                lastEventTimeMs = event.eventTime
                lastSampleTimeMs = event.eventTime
                lastWidthFactor = pt.widthFactor
                activeStroke = mutableListOf(pt)
                onHasStrokesChanged?.invoke(true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val idx = event.findPointerIndex(activePointerId)
                if (idx < 0) return true
                parent?.requestDisallowInterceptTouchEvent(true)
                val isStylus = event.getToolType(idx) == MotionEvent.TOOL_TYPE_STYLUS
                for (h in 0 until event.historySize) {
                    appendSmoothedSample(
                        rawX = event.getHistoricalX(idx, h),
                        rawY = event.getHistoricalY(idx, h),
                        pressure = event.getHistoricalPressure(idx, h),
                        tiltRad = event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, idx, h),
                        orientationRad = event.getHistoricalAxisValue(MotionEvent.AXIS_ORIENTATION, idx, h),
                        isStylus = isStylus,
                        eventTimeMs = event.getHistoricalEventTime(h),
                        tauMs = tauMs,
                        minDistSq = minDistSq
                    )
                }
                appendSmoothedSample(
                    rawX = event.getX(idx),
                    rawY = event.getY(idx),
                    pressure = event.getPressure(idx),
                    tiltRad = event.getAxisValue(MotionEvent.AXIS_TILT, idx),
                    orientationRad = event.getAxisValue(MotionEvent.AXIS_ORIENTATION, idx),
                    isStylus = isStylus,
                    eventTimeMs = event.eventTime,
                    tauMs = tauMs,
                    minDistSq = minDistSq
                )
                invalidate()
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val idx = event.actionIndex
                if (event.getPointerId(idx) == activePointerId) {
                    commitActiveStroke()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                commitActiveStroke()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                // Keep previously committed strokes intact; discard only uncompleted active gesture
                if (activeStroke.isNotEmpty()) {
                    activeStroke.clear()
                    onHasStrokesChanged?.invoke(strokes.isNotEmpty())
                    invalidate()
                }
                activePointerId = MotionEvent.INVALID_POINTER_ID
                return true
            }
            else -> return super.onTouchEvent(event)
        }
    }

    private fun appendSmoothedSample(
        rawX: Float,
        rawY: Float,
        pressure: Float,
        tiltRad: Float,
        orientationRad: Float,
        isStylus: Boolean,
        eventTimeMs: Long,
        tauMs: Float,
        minDistSq: Float
    ) {
        val sampleDt = (eventTimeMs - lastSampleTimeMs).coerceAtLeast(1L).toFloat()
        lastSampleTimeMs = eventTimeMs
        val emaAlpha = if (tauMs <= 0.5f) 1f else (1f - exp(-sampleDt / tauMs)).coerceIn(0.02f, 1f)
        val sx = stabilizedPoint.x + (rawX - stabilizedPoint.x) * emaAlpha
        val sy = stabilizedPoint.y + (rawY - stabilizedPoint.y) * emaAlpha
        val smoothed = Offset(sx, sy)
        val last = activeStroke.lastOrNull()?.offset
        val dx = if (last != null) smoothed.x - last.x else 0f
        val dy = if (last != null) smoothed.y - last.y else 0f
        if (last == null || dx * dx + dy * dy >= minDistSq) {
            val pt = computeSignaturePoint(
                x = smoothed.x,
                y = smoothed.y,
                pressure = pressure,
                tiltRad = tiltRad,
                orientationRad = orientationRad,
                isStylus = isStylus,
                prevOffset = last,
                dtMs = eventTimeMs - lastEventTimeMs,
                prevWidthFactor = lastWidthFactor
            )
            stabilizedPoint = smoothed
            lastEventTimeMs = eventTimeMs
            lastWidthFactor = pt.widthFactor
            activeStroke.add(pt)
        } else {
            stabilizedPoint = smoothed
        }
    }

    private fun commitActiveStroke() {
        parent?.requestDisallowInterceptTouchEvent(false)
        if (activeStroke.isNotEmpty()) {
            val finalStroke = if (activeStroke.size > 1 && activeStroke.last().offset != stabilizedPoint) {
                activeStroke.toList() + activeStroke.last().copy(offset = stabilizedPoint)
            } else {
                activeStroke.toList()
            }
            strokes.add(finalStroke)
            activeStroke.clear()
            onHasStrokesChanged?.invoke(true)
            invalidate()
            onStrokeCommitted?.invoke(renderBitmap())
        }
        activePointerId = MotionEvent.INVALID_POINTER_ID
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceFormSheet(
    toolId: ToolId,
    options: ToolOptions,
    pageCount: Int = 1,
    onUpdateOptions: ((ToolOptions) -> ToolOptions) -> Unit,
    onUpdateOptionsTransient: ((ToolOptions) -> ToolOptions) -> Unit = onUpdateOptions,
    onCommitOptionsHistory: (ToolOptions) -> Unit = {},
    onPickSignatureImage: () -> Unit = {},
    onPickWatermarkImage: () -> Unit = {},
    onDismiss: () -> Unit,
    onProcessNow: () -> Unit
) {
    val tool = ToolCatalog.get(toolId)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = stringResource(tool.titleRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = stringResource(tool.descRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (toolId) {
                    ToolId.SIGN_PDF -> {
                        val penColors = remember {
                            listOf(
                                Color(0xFF111827),
                                Color(0xFF1E3A8A),
                                Color(0xFF1D9BF0),
                                Color(0xFFDC2626),
                                Color(0xFF15803D)
                            )
                        }
                        val penWeights = remember { listOf(3f, 6f, 10f, 14f) }
                        var selectedColor by remember { mutableStateOf(penColors.first()) }
                        var selectedWidth by remember { mutableFloatStateOf(6f) }
                        var stabilization by remember { mutableFloatStateOf(0.55f) }
                        var clearVersion by remember { mutableIntStateOf(0) }
                        var hasLocalStrokes by remember { mutableStateOf(false) }

                        fun applyBitmap(bmp: Bitmap?) {
                            if (bmp == null) return
                            onUpdateOptions { opt ->
                                val b = opt.overlayBox
                                val ratio = bmp.height.toFloat() / bmp.width.coerceAtLeast(1)
                                val fittedH = (b.width * ratio * 0.707f).coerceIn(0.04f, 0.50f)
                                val clampedTop = b.top.coerceIn(0f, 1f - fittedH)
                                opt.copy(
                                    signatureBitmap = bmp,
                                    overlayBox = b.copy(top = clampedTop, height = fittedH)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(170.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .border(
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    RoundedCornerShape(12.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            val sig = options.signatureBitmap
                            if (!hasLocalStrokes) {
                                if (sig != null && !sig.isRecycled) {
                                    Image(
                                        bitmap = sig.asImageBitmap(),
                                        contentDescription = "Signature",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(8.dp)
                                    )
                                } else {
                                    Text(
                                        text = "Gambar tanda tangan di sini",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.Gray
                                    )
                                }
                            }
                            AndroidView(
                                factory = { ctx ->
                                    SignaturePadView(ctx).apply {
                                        onStrokeCommitted = { bmp -> applyBitmap(bmp) }
                                        onHasStrokesChanged = { hasLocalStrokes = it }
                                    }
                                },
                                update = { view ->
                                    view.onStrokeCommitted = { bmp -> applyBitmap(bmp) }
                                    view.onHasStrokesChanged = { hasLocalStrokes = it }
                                    view.updateStyle(
                                        colorArgb = selectedColor.toArgb(),
                                        widthPx = selectedWidth,
                                        stabilizationValue = stabilization,
                                        clearVersion = clearVersion
                                    )
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // Color picker & Line weight controls for drawn signature
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                penColors.forEach { color ->
                                    val isSelected = selectedColor == color
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .border(
                                                width = if (isSelected) 2.dp else 1.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                shape = CircleShape
                                            )
                                            .padding(3.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                            .clickable {
                                                selectedColor = color
                                            }
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                penWeights.forEachIndexed { idx, w ->
                                    val isSelected = selectedWidth == w
                                    val dotDp = (4 + idx * 3).dp
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                            )
                                            .border(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                selectedWidth = w
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(dotDp)
                                                .clip(CircleShape)
                                                .background(selectedColor)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Stabilisasi",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = "${(stabilization * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Slider(
                            value = stabilization,
                            onValueChange = { stabilization = it },
                            valueRange = 0f..1f
                        )

                        if (pageCount > 1) {
                            Text("Terapkan ke Halaman", style = MaterialTheme.typography.labelMedium)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = options.signPageScope == SignPageScope.CURRENT_PAGE,
                                    onClick = { onUpdateOptions { it.copy(signPageScope = SignPageScope.CURRENT_PAGE) } },
                                    label = { Text("Hal. ${options.targetPageIndex + 1}") }
                                )
                                FilterChip(
                                    selected = options.signPageScope == SignPageScope.SELECTED_PAGES,
                                    onClick = {
                                        onUpdateOptions { opt ->
                                            val seeded = opt.selectedPageIndices.ifEmpty { listOf(opt.targetPageIndex) }
                                            opt.copy(
                                                signPageScope = SignPageScope.SELECTED_PAGES,
                                                selectedPageIndices = seeded
                                            )
                                        }
                                    },
                                    label = { Text("Pilih") }
                                )
                                FilterChip(
                                    selected = options.signPageScope == SignPageScope.ALL_PAGES,
                                    onClick = { onUpdateOptions { it.copy(signPageScope = SignPageScope.ALL_PAGES) } },
                                    label = { Text("Semua ($pageCount)") }
                                )
                            }

                            if (options.signPageScope == SignPageScope.SELECTED_PAGES) {
                                val pagesList = remember(pageCount) { (0 until pageCount).toList() }
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(pagesList, key = { it }) { idx ->
                                        val selected = idx in options.selectedPageIndices
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                onUpdateOptions { opt ->
                                                    val next = if (idx in opt.selectedPageIndices) {
                                                        (opt.selectedPageIndices - idx).ifEmpty { listOf(idx) }
                                                    } else {
                                                        (opt.selectedPageIndices + idx).sorted()
                                                    }
                                                    opt.copy(selectedPageIndices = next)
                                                }
                                            },
                                            label = { Text("${idx + 1}") }
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clearVersion++
                                    hasLocalStrokes = false
                                    onUpdateOptions { it.copy(signatureBitmap = null) }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Bersihkan")
                            }
                            Button(
                                onClick = {
                                    clearVersion++
                                    hasLocalStrokes = false
                                    onPickSignatureImage()
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pilih Gambar")
                            }
                        }
                    }

                    ToolId.WATERMARK_PDF -> {
                        // Live preview inside drawer so user can see rotation & opacity clearly
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clipToBounds()
                                .background(Color.White)
                                .border(
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    RoundedCornerShape(12.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            val wmBmp = options.watermarkBitmap
                            if (options.watermarkMode == WatermarkMode.IMAGE && wmBmp != null && !wmBmp.isRecycled) {
                                Image(
                                    bitmap = wmBmp.asImageBitmap(),
                                    contentDescription = "Watermark Preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(72.dp)
                                        .graphicsLayer {
                                            alpha = options.watermarkOpacity
                                            rotationZ = options.watermarkRotation
                                            scaleX = options.watermarkScale
                                            scaleY = options.watermarkScale
                                        }
                                )
                            } else {
                                Text(
                                    text = options.watermarkText.ifBlank { "CONFIDENTIAL" },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(options.watermarkColorArgb).copy(alpha = options.watermarkOpacity),
                                    modifier = Modifier.graphicsLayer {
                                        rotationZ = options.watermarkRotation
                                        scaleX = options.watermarkScale
                                        scaleY = options.watermarkScale
                                    }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = options.watermarkMode == WatermarkMode.TEXT,
                                onClick = { onUpdateOptions { it.copy(watermarkMode = WatermarkMode.TEXT) } },
                                label = { Text("Teks") }
                            )
                            FilterChip(
                                selected = options.watermarkMode == WatermarkMode.IMAGE,
                                onClick = { onUpdateOptions { it.copy(watermarkMode = WatermarkMode.IMAGE) } },
                                label = { Text("Gambar") }
                            )
                        }

                        if (options.watermarkMode == WatermarkMode.TEXT) {
                            OutlinedTextField(
                                value = options.watermarkText,
                                onValueChange = { txt -> onUpdateOptions { it.copy(watermarkText = txt) } },
                                label = { Text("Teks Watermark") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            val watermarkColors = remember {
                                listOf(
                                    0xFF787878.toInt(), // Gray (default)
                                    0xFF1A1A1A.toInt(), // Black
                                    0xFFD32F2F.toInt(), // Red
                                    0xFF1D9BF0.toInt(), // Blue
                                    0xFF1E3A8A.toInt(), // Navy
                                    0xFF2E7D32.toInt(), // Green
                                    0xFFE65100.toInt()  // Orange
                                )
                            }
                            Text(
                                text = "Warna",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                watermarkColors.forEach { argb ->
                                    val isSelected = options.watermarkColorArgb == argb
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .border(
                                                width = if (isSelected) 2.dp else 1.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                shape = CircleShape
                                            )
                                            .padding(3.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .clickable {
                                                onUpdateOptions { it.copy(watermarkColorArgb = argb) }
                                            }
                                    )
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onPickWatermarkImage()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (options.watermarkBitmap == null) "Pilih Gambar Watermark" else "Ganti Gambar Watermark")
                            }
                        }

                        var scaleSnapshot by remember { mutableStateOf<ToolOptions?>(null) }
                        Text(
                            text = "Ukuran: ${(options.watermarkScale * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = options.watermarkScale,
                            onValueChange = { s ->
                                if (scaleSnapshot == null) scaleSnapshot = options
                                onUpdateOptionsTransient { it.copy(watermarkScale = s) }
                            },
                            onValueChangeFinished = {
                                scaleSnapshot?.let(onCommitOptionsHistory)
                                scaleSnapshot = null
                            },
                            valueRange = 0.4f..2.0f
                        )

                        var rotSnapshot by remember { mutableStateOf<ToolOptions?>(null) }
                        Text(
                            text = "Rotasi: ${options.watermarkRotation.roundToInt()}°",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = options.watermarkRotation,
                            onValueChange = { deg ->
                                if (rotSnapshot == null) rotSnapshot = options
                                onUpdateOptionsTransient { it.copy(watermarkRotation = deg) }
                            },
                            onValueChangeFinished = {
                                rotSnapshot?.let(onCommitOptionsHistory)
                                rotSnapshot = null
                            },
                            valueRange = 0f..360f
                        )

                        var opacitySnapshot by remember { mutableStateOf<ToolOptions?>(null) }
                        Text(
                            text = "Transparansi: ${(options.watermarkOpacity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = options.watermarkOpacity,
                            onValueChange = { a ->
                                if (opacitySnapshot == null) opacitySnapshot = options
                                onUpdateOptionsTransient { it.copy(watermarkOpacity = a) }
                            },
                            onValueChangeFinished = {
                                opacitySnapshot?.let(onCommitOptionsHistory)
                                opacitySnapshot = null
                            },
                            valueRange = 0.1f..0.85f
                        )
                    }

                    ToolId.CREATE_FORM -> {
                        OutlinedTextField(
                            value = options.formFieldName,
                            onValueChange = { name -> onUpdateOptions { it.copy(formFieldName = name) } },
                            label = { Text("Nama Field AcroForm") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = options.formFieldDefaultValue,
                            onValueChange = { v -> onUpdateOptions { it.copy(formFieldDefaultValue = v) } },
                            label = { Text("Nilai Default (opsional)") },
                            singleLine = !options.formFieldMultiline,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Ukuran Font", style = MaterialTheme.typography.labelMedium)
                            Text(
                                text = if (options.formFieldFontSizePt == 0) "Otomatis (sesuai tinggi kotak)"
                                else "${options.formFieldFontSizePt} pt",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        var fontSizeSnapshot by remember { mutableStateOf<ToolOptions?>(null) }
                        Slider(
                            value = options.formFieldFontSizePt.toFloat(),
                            onValueChange = { v ->
                                if (fontSizeSnapshot == null) fontSizeSnapshot = options
                                onUpdateOptionsTransient { it.copy(formFieldFontSizePt = v.roundToInt()) }
                            },
                            onValueChangeFinished = {
                                fontSizeSnapshot?.let(onCommitOptionsHistory)
                                fontSizeSnapshot = null
                            },
                            valueRange = 0f..36f
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = options.formFieldMultiline,
                                onClick = { onUpdateOptions { it.copy(formFieldMultiline = !it.formFieldMultiline) } },
                                label = { Text("Multiline") }
                            )
                            FilterChip(
                                selected = options.formFieldRequired,
                                onClick = { onUpdateOptions { it.copy(formFieldRequired = !it.formFieldRequired) } },
                                label = { Text("Wajib diisi") }
                            )
                        }
                    }

                    ToolId.REDACT_PDF -> {
                        Text(
                            text = "Konten yang dihapus permanen",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = "Teks, gambar, dan tautan di dalam area kotak akan dihapus permanen tanpa menyisakan kotak hitam atau putih.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    ToolId.FILL_FORM -> {
                        if (options.formFieldValues.isEmpty()) {
                            Text(
                                text = "Tidak ada field AcroForm terdeteksi di PDF ini.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            options.formFieldValues.forEach { (key, value) ->
                                OutlinedTextField(
                                    value = value,
                                    onValueChange = { next ->
                                        onUpdateOptions { opt ->
                                            opt.copy(formFieldValues = opt.formFieldValues + (key to next))
                                        }
                                    },
                                    label = { Text(key) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    ToolId.EDIT_TEXT -> {
                        val allLines = options.ocrLinesByPage.values.flatten()
                        val selectedLine = allLines.firstOrNull { it.id == options.selectedTextLineId }
                        val currentPageLines = options.ocrLinesByPage[options.targetPageIndex].orEmpty()

                        if (selectedLine != null) {
                            val existingEdit = options.textEdits[selectedLine.id]
                            var draftText by remember(selectedLine.id, existingEdit?.newText) {
                                mutableStateOf(existingEdit?.newText ?: selectedLine.text)
                            }
                            var draftBgColor by remember(selectedLine.id, existingEdit) {
                                mutableStateOf<Int?>(if (existingEdit != null) existingEdit.bgColorArgb else selectedLine.bgColorArgb)
                            }
                            var draftTextColor by remember(selectedLine.id, existingEdit?.textColorArgb) {
                                mutableStateOf(existingEdit?.textColorArgb ?: selectedLine.textColorArgb)
                            }
                            var draftFontScale by remember(selectedLine.id, existingEdit?.fontSizeScale) {
                                mutableFloatStateOf(existingEdit?.fontSizeScale ?: 1.0f)
                            }
                            var draftFontFamily by remember(selectedLine.id, existingEdit?.fontFamily) {
                                mutableStateOf(
                                    existingEdit?.fontFamily ?: if (selectedLine.isFontApplicable && selectedLine.rawFontName != null) {
                                        PdfFontFamily.SOURCE
                                    } else {
                                        selectedLine.fontFamily
                                    }
                                )
                            }
                            var draftBold by remember(selectedLine.id, existingEdit?.isBold) {
                                mutableStateOf(existingEdit?.isBold ?: selectedLine.isBold)
                            }
                            var draftItalic by remember(selectedLine.id, existingEdit?.isItalic) {
                                mutableStateOf(existingEdit?.isItalic ?: selectedLine.isItalic)
                            }
                            var showAdvancedStyle by remember(selectedLine.id) {
                                mutableStateOf(false)
                            }

                            val fgPresets = remember(selectedLine.id) {
                                listOf(
                                    selectedLine.textColorArgb,
                                    0xFF000000.toInt(),
                                    0xFFFFFFFF.toInt(),
                                    0xFF4B5563.toInt(),
                                    0xFFD32F2F.toInt(),
                                    0xFF1D9BF0.toInt(),
                                    0xFF1E3A8A.toInt(),
                                    0xFF2E7D32.toInt()
                                ).distinct()
                            }
                            val bgPresets = remember(selectedLine.id) {
                                listOf(
                                    selectedLine.bgColorArgb,
                                    0xFFFFFFFF.toInt(),
                                    0xFFF4F5F7.toInt(),
                                    0xFFFEF3C7.toInt(),
                                    0xFFE3F3FE.toInt(),
                                    0xFF1A1A1A.toInt(),
                                    0xFF1E3A8A.toInt(),
                                    0xFFD32F2F.toInt()
                                ).distinct()
                            }

                            Text(
                                text = "Teks Terpilih (Hal. ${selectedLine.pageIndex + 1})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            // Live preview box reflecting background color, text color, weight, and size
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(draftBgColor?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                                    .border(
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = draftText.ifBlank { "(dihapus)" },
                                    color = Color(draftTextColor),
                                    fontWeight = if (draftBold) FontWeight.Bold else FontWeight.Normal,
                                    fontStyle = if (draftItalic) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
                                    fontFamily = when (
                                        if (draftFontFamily == PdfFontFamily.SOURCE) selectedLine.fontFamily else draftFontFamily
                                    ) {
                                        PdfFontFamily.SOURCE, PdfFontFamily.SANS -> androidx.compose.ui.text.font.FontFamily.SansSerif
                                        PdfFontFamily.SERIF -> androidx.compose.ui.text.font.FontFamily.Serif
                                        PdfFontFamily.MONO -> androidx.compose.ui.text.font.FontFamily.Monospace
                                    },
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = MaterialTheme.typography.bodyLarge.fontSize * draftFontScale.coerceIn(0.6f, 1.8f)
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedTextField(
                                value = draftText,
                                onValueChange = { draftText = it },
                                label = { Text("Ubah teks") },
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Collapsible advanced style expander (font size, weight, text & background colors)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showAdvancedStyle = !showAdvancedStyle }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Palette,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "Gaya Lanjutan",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            // Mini preview dots for current text & background colors
                                            Box(
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(draftTextColor))
                                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clip(CircleShape)
                                                    .background(draftBgColor?.let { Color(it) } ?: Color.Transparent)
                                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                            )
                                            Icon(
                                                imageVector = if (showAdvancedStyle) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                                contentDescription = if (showAdvancedStyle) "Tutup gaya lanjutan" else "Buka gaya lanjutan",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }

                                    AnimatedVisibility(visible = showAdvancedStyle) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            HorizontalDivider()

                                            // Detected font family + guard banner if font cannot be applied directly
                                            if (selectedLine.rawFontName != null) {
                                                Text(
                                                    text = if (selectedLine.isFontApplicable) {
                                                        "Font terdeteksi: ${selectedLine.rawFontName}"
                                                    } else {
                                                        "Font '${selectedLine.rawFontName}' tidak didukung langsung — menggunakan fallback ${draftFontFamily.label}."
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (selectedLine.isFontApplicable) {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    } else {
                                                        MaterialTheme.colorScheme.error
                                                    }
                                                )
                                            } else {
                                                Text(
                                                    text = "Font asli tidak terdeteksi (scan/gambar) — menggunakan fallback ${draftFontFamily.label}.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Font",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    modifier = Modifier.padding(end = 4.dp)
                                                )
                                                val availableFamilies = remember(selectedLine.id) {
                                                    if (selectedLine.isFontApplicable && selectedLine.rawFontName != null) {
                                                        listOf(PdfFontFamily.SOURCE, PdfFontFamily.SANS, PdfFontFamily.SERIF, PdfFontFamily.MONO)
                                                    } else {
                                                        listOf(PdfFontFamily.SANS, PdfFontFamily.SERIF, PdfFontFamily.MONO)
                                                    }
                                                }
                                                availableFamilies.forEach { family ->
                                                    val chipLabel = if (family == PdfFontFamily.SOURCE && selectedLine.rawFontName != null) {
                                                        selectedLine.rawFontName.substringBefore('-').take(10)
                                                    } else {
                                                        family.label
                                                    }
                                                    FilterChip(
                                                        selected = draftFontFamily == family,
                                                        onClick = { draftFontFamily = family },
                                                        label = { Text(chipLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                                    )
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("Ukuran Font", style = MaterialTheme.typography.labelMedium)
                                                Text(
                                                    text = "${(draftFontScale * 100).roundToInt()}%",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                            Slider(
                                                value = draftFontScale,
                                                onValueChange = { draftFontScale = it },
                                                valueRange = 0.5f..2.0f
                                            )

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Ketebalan",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    modifier = Modifier.padding(end = 4.dp)
                                                )
                                                FilterChip(
                                                    selected = !draftBold,
                                                    onClick = { draftBold = false },
                                                    label = { Text("Normal") }
                                                )
                                                FilterChip(
                                                    selected = draftBold,
                                                    onClick = { draftBold = true },
                                                    label = { Text("Tebal", fontWeight = FontWeight.Bold) }
                                                )
                                                FilterChip(
                                                    selected = draftItalic,
                                                    onClick = { draftItalic = !draftItalic },
                                                    label = {
                                                        Text(
                                                            "Miring",
                                                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                                        )
                                                    }
                                                )
                                            }

                                            Text("Warna Teks", style = MaterialTheme.typography.labelMedium)
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                fgPresets.forEach { argb ->
                                                    val isSelected = draftTextColor == argb
                                                    Box(
                                                        modifier = Modifier
                                                            .size(26.dp)
                                                            .clip(CircleShape)
                                                            .border(
                                                                width = if (isSelected) 2.dp else 1.dp,
                                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                                shape = CircleShape
                                                            )
                                                            .padding(3.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(argb))
                                                            .clickable { draftTextColor = argb }
                                                    )
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("Warna Latar", style = MaterialTheme.typography.labelMedium)
                                                FilterChip(
                                                    selected = draftBgColor == null,
                                                    onClick = {
                                                        draftBgColor = if (draftBgColor == null) selectedLine.bgColorArgb else null
                                                    },
                                                    label = { Text("Transparan") }
                                                )
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                bgPresets.forEach { argb ->
                                                    val isSelected = draftBgColor == argb
                                                    Box(
                                                        modifier = Modifier
                                                            .size(26.dp)
                                                            .clip(CircleShape)
                                                            .border(
                                                                width = if (isSelected) 2.dp else 1.dp,
                                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                                shape = CircleShape
                                                            )
                                                            .padding(3.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(argb))
                                                            .clickable { draftBgColor = argb }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onUpdateOptions { opt ->
                                            opt.copy(
                                                textEdits = opt.textEdits - selectedLine.id,
                                                selectedTextLineId = null
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text(if (existingEdit != null) "Hapus Edit" else "Batal")
                                }
                                Button(
                                    onClick = {
                                        onUpdateOptions { opt ->
                                            val updatedEdits = opt.textEdits + (
                                                selectedLine.id to TextLineEdit(
                                                    id = selectedLine.id,
                                                    pageIndex = selectedLine.pageIndex,
                                                    originalText = selectedLine.text,
                                                    newText = draftText,
                                                    box = selectedLine.box,
                                                    bgColorArgb = draftBgColor,
                                                    textColorArgb = draftTextColor,
                                                    fontSizeScale = draftFontScale,
                                                    fontFamily = draftFontFamily,
                                                    sourceFontName = if (draftFontFamily == PdfFontFamily.SOURCE) selectedLine.rawFontName else null,
                                                    fallbackFontFamily = if (draftFontFamily == PdfFontFamily.SOURCE) selectedLine.fontFamily else draftFontFamily,
                                                    isBold = draftBold,
                                                    isItalic = draftItalic
                                                )
                                            )
                                            opt.copy(textEdits = updatedEdits, selectedTextLineId = null)
                                        }
                                        onDismiss()
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Terapkan")
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Ketuk kotak teks pada halaman untuk mengedit (${currentPageLines.size} terdeteksi).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        onUpdateOptions { opt ->
                                            opt.copy(ocrLinesByPage = opt.ocrLinesByPage - opt.targetPageIndex)
                                        }
                                        onDismiss()
                                    }
                                ) {
                                    Text("Pindai Ulang")
                                }
                            }
                        }

                        if (options.textEdits.isNotEmpty()) {
                            HorizontalDivider()
                            Text(
                                text = "Perubahan (${options.textEdits.size})",
                                style = MaterialTheme.typography.labelMedium
                            )
                            options.textEdits.values.forEach { edit ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, Color(0xFFD97706).copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onUpdateOptions {
                                                it.copy(
                                                    targetPageIndex = edit.pageIndex,
                                                    selectedTextLineId = edit.id
                                                )
                                            }
                                        }
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                        Text(
                                            text = "Hal. ${edit.pageIndex + 1}: ${edit.originalText}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = edit.newText.ifBlank { "(dihapus)" },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider()
                        Text(
                            text = "Cari & Ganti Global (opsional)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = options.findText,
                            onValueChange = { f -> onUpdateOptions { it.copy(findText = f) } },
                            label = { Text("Cari teks") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = options.replaceText,
                            onValueChange = { r -> onUpdateOptions { it.copy(replaceText = r) } },
                            label = { Text("Ganti dengan") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    ToolId.EDIT_METADATA -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = options.clearMetadata,
                                onCheckedChange = { c -> onUpdateOptions { it.copy(clearMetadata = c) } }
                            )
                            Text("Hapus seluruh metadata (anonimisasi)")
                        }
                        if (options.clearMetadata) {
                            Text(
                                text = "Semua kolom info, tanggal pembuatan/ubah, key kustom, dan metadata XMP akan dihapus permanen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            OutlinedTextField(
                                value = options.metaTitle,
                                onValueChange = { v -> onUpdateOptions { it.copy(metaTitle = v) } },
                                label = { Text("Judul (Title)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = options.metaAuthor,
                                onValueChange = { v -> onUpdateOptions { it.copy(metaAuthor = v) } },
                                label = { Text("Penulis (Author)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = options.metaSubject,
                                onValueChange = { v -> onUpdateOptions { it.copy(metaSubject = v) } },
                                label = { Text("Subjek (Subject)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = options.metaKeywords,
                                onValueChange = { v -> onUpdateOptions { it.copy(metaKeywords = v) } },
                                label = { Text("Kata Kunci (Keywords)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = options.metaCreator,
                                onValueChange = { v -> onUpdateOptions { it.copy(metaCreator = v) } },
                                label = { Text("Pembuat (Creator)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = options.metaProducer,
                                onValueChange = { v -> onUpdateOptions { it.copy(metaProducer = v) } },
                                label = { Text("Produsen (Producer)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    ToolId.PROTECT_PDF, ToolId.UNLOCK_PDF -> {
                        OutlinedTextField(
                            value = options.password,
                            onValueChange = { pwd -> onUpdateOptions { it.copy(password = pwd) } },
                            label = {
                                Text(
                                    if (toolId == ToolId.PROTECT_PDF) "Password Enkripsi (AES-256)"
                                    else "Password PDF"
                                )
                            },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    ToolId.PAGE_NUMBERS -> {
                        Text("Posisi Footer", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                PageNumberAlignment.LEFT to "Kiri",
                                PageNumberAlignment.CENTER to "Tengah",
                                PageNumberAlignment.RIGHT to "Kanan"
                            ).forEach { (align, label) ->
                                FilterChip(
                                    selected = options.pageNumberAlignment == align,
                                    onClick = { onUpdateOptions { it.copy(pageNumberAlignment = align) } },
                                    label = { Text(label) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = options.pageNumberStart.toString(),
                            onValueChange = { raw ->
                                val num = raw.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                onUpdateOptions { it.copy(pageNumberStart = num) }
                            },
                            label = { Text("Mulai dari nomor") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    ToolId.PAGE_LAYOUT -> {
                        Text("Tata Letak Halaman", style = MaterialTheme.typography.labelMedium)
                        val modes = listOf(
                            LayoutMode.NUP_2X1 to "N-up 2x1 (2 halaman per lembar)",
                            LayoutMode.NORMALIZE_A4 to "Standarisasi Ukuran A4",
                            LayoutMode.CROP_MARGINS to "Crop Margin (6%)",
                            LayoutMode.SPLIT_HALF to "Bagi 2 Halaman (Kiri / Kanan)"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            modes.forEach { (mode, label) ->
                                FilterChip(
                                    selected = options.layoutMode == mode,
                                    onClick = { onUpdateOptions { it.copy(layoutMode = mode) } },
                                    label = { Text(label) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    ToolId.PDF_TO_IMAGES, ToolId.EXTRACT_IMAGES -> {
                        Text("Format Ekspor Gambar", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ImageExportFormat.entries.forEach { fmt ->
                                FilterChip(
                                    selected = options.imageExportFormat == fmt,
                                    onClick = { onUpdateOptions { it.copy(imageExportFormat = fmt) } },
                                    label = { Text(fmt.name) }
                                )
                            }
                        }
                    }

                    ToolId.PDF_TO_WORD -> {
                        Text(
                            text = stringResource(R.string.pdf_to_word_mode_title),
                            style = MaterialTheme.typography.labelMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = options.pdfToWordMode == PdfToWordMode.EDITABLE_LAYOUT,
                                onClick = {
                                    onUpdateOptions { it.copy(pdfToWordMode = PdfToWordMode.EDITABLE_LAYOUT) }
                                },
                                label = { Text(stringResource(R.string.pdf_to_word_mode_editable)) }
                            )
                            FilterChip(
                                selected = options.pdfToWordMode == PdfToWordMode.EXACT_VISUAL,
                                onClick = {
                                    onUpdateOptions { it.copy(pdfToWordMode = PdfToWordMode.EXACT_VISUAL) }
                                },
                                label = { Text(stringResource(R.string.pdf_to_word_mode_visual)) }
                            )
                        }
                        Text(
                            text = if (options.pdfToWordMode == PdfToWordMode.EDITABLE_LAYOUT) {
                                stringResource(R.string.pdf_to_word_mode_editable_desc)
                            } else {
                                stringResource(R.string.pdf_to_word_mode_visual_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    ToolId.PDF_TO_EXCEL -> {
                        Text(
                            text = stringResource(R.string.pdf_to_excel_mode_title),
                            style = MaterialTheme.typography.labelMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = options.pdfToExcelMode == PdfToExcelMode.WITH_TEXT,
                                onClick = {
                                    onUpdateOptions { it.copy(pdfToExcelMode = PdfToExcelMode.WITH_TEXT) }
                                },
                                label = { Text(stringResource(R.string.pdf_to_excel_mode_with_text)) }
                            )
                            FilterChip(
                                selected = options.pdfToExcelMode == PdfToExcelMode.TABLE_ONLY,
                                onClick = {
                                    onUpdateOptions { it.copy(pdfToExcelMode = PdfToExcelMode.TABLE_ONLY) }
                                },
                                label = { Text(stringResource(R.string.pdf_to_excel_mode_table_only)) }
                            )
                        }
                        Text(
                            text = if (options.pdfToExcelMode == PdfToExcelMode.WITH_TEXT) {
                                stringResource(R.string.pdf_to_excel_mode_with_text_desc)
                            } else {
                                stringResource(R.string.pdf_to_excel_mode_table_only_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    ToolId.WEB_TO_PDF -> {
                        OutlinedTextField(
                            value = options.htmlContent,
                            onValueChange = { html -> onUpdateOptions { it.copy(htmlContent = html) } },
                            label = { Text("Tempel kode HTML di sini...") },
                            minLines = 5,
                            maxLines = 10,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Ukuran Kertas", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PaperSize.entries.forEach { size ->
                                FilterChip(
                                    selected = options.paperSize == size,
                                    onClick = { onUpdateOptions { it.copy(paperSize = size) } },
                                    label = { Text(size.name) }
                                )
                            }
                        }
                    }

                    else -> Unit
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Selesai")
                }
                if (toolId != ToolId.SIGN_PDF) {
                    Button(
                        onClick = {
                            onDismiss()
                            onProcessNow()
                        },
                        enabled = !toolMissingRequiredInput(toolId, options),
                        modifier = Modifier.weight(1.2f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(stringResource(R.string.ws_process_now))
                    }
                }
            }
        }
    }
}
