package com.martian.clockwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Exact 1:1 Android Canvas renderer of the Martian Clock SVG dial (viewBox="-225 -225 450 450")
 * from index.html.
 *
 * Renders:
 * - Outermost Solar Angular Position Rim (r = 216), 15° ticks & elevation labels,
 *   4 cardinal labels, Chrone Sol rim segment, and crawling Sun orb
 * - Main Dial Group (scale 1.0 normally, scale 0.585 in Leap Chrone):
 *   Progress ring (r = 190), Archons (1-25), Normal-mode thin watchmaker gears,
 *   Chrones (1-10), Seconds (1-355), Recess veil & Lock halo, Digital seconds,
 *   3 hands + center cap
 * - Leap Chrone Layers (when inLeapChrone == true):
 *   Inner 7-wheel skeleton train (scale 0.92), Epicyclic sun/annulus/8x3 planetary
 *   gear train (scale 0.955), and 4th Outermost Leap Chrone 355s ring with orb & trail
 *
 * Zero sound effects.
 */
object MartianClockRenderer {

    // Exact palette from index.html
    private val ARCH_C = Color.parseColor("#3BBF77")
    private val CHR_C = Color.parseColor("#EEF8E3")
    private val SEC_C = Color.parseColor("#E8BE5A")
    private val LEAP_C = Color.parseColor("#F5D996")
    private val ACCENT_GOLD = Color.parseColor("#E0B25A")
    private val BRIGHT_BRASS = Color.parseColor("#FFE3A8")
    private val NIGHT_GREEN = Color.parseColor("#8FD3A5")
    private val DARK_BRONZE = Color.parseColor("#C99846")
    private val SEC_MINOR_TICK = Color.parseColor("#5E4628")
    private val SEC_LABEL_NUM = Color.parseColor("#DFD0C0")
    private val LEAP_MINOR_TICK = Color.parseColor("#7D6840")
    private val LEAP_LABEL_NUM = Color.parseColor("#F5E8C8")
    private val CENTER_CAP_FILL = Color.parseColor("#2A1610")
    private val SUN_CORE_STROKE = Color.parseColor("#180B06")
    private val LEAP_ORB_HI = Color.parseColor("#FFF2E6")

    private const val SOLAR_R_OUT = 216f
    private const val LEAP_R_OUTER = 190f
    private const val LEAP_R_INNER = 152f
    private const val K_IN = 0.86f

    private enum class GearType { INVOLUTE, CROWN, ESCAPE }

    private data class GearSpec(
        val cx: Float,
        val cy: Float,
        val teeth: Int,
        val rTip: Float,
        val rRoot: Float,
        val spokes: Int,
        val innerTeeth: Int = 0,
        val innerRTip: Float = 0f,
        val innerRRoot: Float = 0f,
        val type: GearType = GearType.INVOLUTE,
        val strokeWidth: Float = 0.85f,
        val opacity: Float = 0.82f,
        val bright: Boolean = false,
        val speedRatio: Float = 1.0f,
        val phase: Float = 0f
    )

    // Normal-clock thin watchmaker train (N1..N5, S1..S4) — exact coordinates from index.html
    private val normalClockTrain = listOf(
        GearSpec(-55.64f, -79.46f, 22, 23.60f, 20.40f, 5, 10, 10.20f, 8.20f, GearType.CROWN, 0.58f, 0.44f, true, -0.6818f, 0.45f),
        GearSpec(-111.09f, -87.25f, 34, 35.80f, 32.20f, 6, 12, 13.50f, 11.20f, GearType.INVOLUTE, 0.58f, 0.42f, false, 0.4412f, 7.59f),
        GearSpec(-131.32f, -37.18f, 20, 21.60f, 18.40f, 4, 8, 8.80f, 7.00f, GearType.INVOLUTE, 0.54f, 0.40f, true, -0.7500f, 10.50f),
        GearSpec(-27.40f, -104.88f, 16, 17.50f, 14.50f, 4, 0, 0f, 0f, GearType.INVOLUTE, 0.54f, 0.42f, true, 0.9375f, 0.88f),
        GearSpec(16.58f, -106.42f, 28, 29.80f, 26.20f, 5, 10, 11.20f, 9.20f, GearType.INVOLUTE, 0.56f, 0.42f, false, -0.5357f, 2.79f),
        GearSpec(74.86f, 58.49f, 20, 21.60f, 18.40f, 5, 8, 8.80f, 7.00f, GearType.INVOLUTE, 0.56f, 0.44f, true, -0.7500f, 17.00f),
        GearSpec(123.38f, 46.39f, 30, 31.80f, 28.20f, 6, 10, 11.80f, 9.60f, GearType.INVOLUTE, 0.58f, 0.42f, false, 0.5000f, 7.33f),
        GearSpec(58.43f, 89.39f, 15, 16.60f, 13.40f, 3, 6, 7.20f, 5.60f, GearType.ESCAPE, 0.54f, 0.44f, true, 1.0000f, 12.67f),
        GearSpec(22.27f, 104.00f, 24, 25.60f, 22.40f, 4, 8, 9.50f, 7.60f, GearType.CROWN, 0.56f, 0.42f, false, -0.6250f, 1.33f)
    )

    // Leap Chrone inner 7-wheel interconnected skeleton train (drawn 7 -> 1)
    private val innerLeapTrain = listOf(
        GearSpec(62.0f * K_IN, -56.0f * K_IN, 46, 49.5f * K_IN, 42.5f * K_IN, 7, 16, 17.5f * K_IN, 14.8f * K_IN, GearType.INVOLUTE, 0.88f * 1.12f, 0.82f, false, 0.3500f, 0.00f),
        GearSpec(-7.3f * K_IN, -65.7f * K_IN, 24, 26.5f * K_IN, 21.5f * K_IN, 5, 10, 12.0f * K_IN, 9.8f * K_IN, GearType.CROWN, 0.84f * 1.12f, 0.82f, false, -0.6708f, 0.74f),
        GearSpec(-53.3f * K_IN, -27.2f * K_IN, 36, 39.2f * K_IN, 32.8f * K_IN, 6, 14, 15.5f * K_IN, 13.0f * K_IN, GearType.INVOLUTE, 0.86f * 1.12f, 0.82f, false, 0.4472f, 7.96f),
        GearSpec(-62.3f * K_IN, 24.1f * K_IN, 16, 18.2f * K_IN, 13.8f * K_IN, 4, 8, 9.5f * K_IN, 7.6f * K_IN, GearType.INVOLUTE, 0.80f * 1.12f, 0.82f, false, -1.0062f, 3.18f),
        GearSpec(-34.8f * K_IN, 63.4f * K_IN, 32, 35.0f * K_IN, 29.0f * K_IN, 5, 12, 13.8f * K_IN, 11.4f * K_IN, GearType.INVOLUTE, 0.84f * 1.12f, 0.82f, false, 0.5031f, 7.81f),
        GearSpec(11.1f * K_IN, 59.4f * K_IN, 14, 15.8f * K_IN, 12.2f * K_IN, 3, 6, 7.8f * K_IN, 6.2f * K_IN, GearType.ESCAPE, 0.78f * 1.12f, 0.82f, false, -1.1500f, 4.35f),
        GearSpec(49.1f * K_IN, 41.6f * K_IN, 28, 30.8f * K_IN, 25.2f * K_IN, 5, 10, 11.8f * K_IN, 9.8f * K_IN, GearType.CROWN, 0.82f * 1.12f, 0.82f, false, 0.5750f, 5.18f)
    )

    fun renderBitmap(state: MartianTime.MartianState, sizePx: Int = 720): Bitmap {
        val clampedSize = sizePx.coerceIn(256, 900)
        val bmp = Bitmap.createBitmap(clampedSize, clampedSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        draw(canvas, clampedSize.toFloat(), clampedSize.toFloat(), state)
        return bmp
    }

    fun draw(canvas: Canvas, width: Float, height: Float, state: MartianTime.MartianState) {
        val minDim = minOf(width, height)
        if (minDim <= 0f) return

        val scale = minDim / 450f
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        canvas.scale(scale, scale)

        // 1. Inner 7-wheel skeleton train (Leap Chrone only, behind shrunk main dial)
        if (state.inLeapChrone) {
            drawInnerLeapGears(canvas, state.gearAngleDeg.toFloat())
        }

        // 2. Main Dial Group (normal scale 1.0, shrunk to 0.585 during Leap Chrone)
        canvas.save()
        if (state.inLeapChrone) {
            canvas.scale(0.585f, 0.585f)
        }
        drawMainDial(canvas, state)
        canvas.restore()

        // 3. Leap Chrone Epicyclic Gears & 4th Outermost Leap Chrone 355s Ring
        if (state.inLeapChrone) {
            drawEpicyclicChannelGears(canvas, state.gearAngleDeg.toFloat())
            drawLeapChroneRing(canvas, state)
        }

        // 4. Outermost 4th Dial: Solar Angular Position Rim (r = 216) & Sun Orb
        drawSolarRim(canvas, state)
        drawSolarOrb(canvas, state)

        canvas.restore()
    }

    private fun drawMainDial(canvas: Canvas, state: MartianTime.MartianState) {
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.SANS_SERIF
        }

        // Progress Ring (r = 190, #E0B25A, sw=3.2, op=0.9, starts -90°)
        strokePaint.color = ACCENT_GOLD
        strokePaint.alpha = (0.90f * 255).toInt()
        strokePaint.strokeWidth = 3.2f
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.pathEffect = null
        val progRect = RectF(-190f, -190f, 190f, 190f)
        canvas.drawArc(progRect, -90f, (state.mainProgress * 360.0).toFloat(), false, strokePaint)
        strokePaint.strokeCap = Paint.Cap.BUTT

        // 1. ARCHONS RING (1-25)
        fillPaint.color = Color.argb((0.24f * 255).toInt(), 15, 36, 25)
        canvas.drawCircle(0f, 0f, 182f, fillPaint)

        strokePaint.color = ARCH_C
        strokePaint.alpha = 255
        strokePaint.strokeWidth = 2.0f
        strokePaint.pathEffect = null
        canvas.drawCircle(0f, 0f, 182f, strokePaint)

        strokePaint.strokeWidth = 1.0f
        strokePaint.pathEffect = DashPathEffect(floatArrayOf(3f, 3f), 0f)
        canvas.drawCircle(0f, 0f, 128f, strokePaint)
        strokePaint.pathEffect = null

        for (i in 0 until 25) {
            val displayNum = if (i == 0) 25 else i
            val isMajor = displayNum % 5 == 0
            val a = (i * 360.0 / 25.0 - 90.0) * PI / 180.0
            val r2 = if (isMajor) 167f else 173f
            strokePaint.color = ARCH_C
            strokePaint.alpha = 255
            strokePaint.strokeWidth = if (isMajor) 2.4f else 1.1f
            canvas.drawLine(
                (182.0 * cos(a)).toFloat(), (182.0 * sin(a)).toFloat(),
                (r2 * cos(a)).toFloat(), (r2 * sin(a)).toFloat(),
                strokePaint
            )

            val aHalf = ((i + 0.5) * 360.0 / 25.0 - 90.0) * PI / 180.0
            strokePaint.strokeWidth = 0.8f
            canvas.drawLine(
                (182.0 * cos(aHalf)).toFloat(), (182.0 * sin(aHalf)).toFloat(),
                (177.0 * cos(aHalf)).toFloat(), (177.0 * sin(aHalf)).toFloat(),
                strokePaint
            )

            textPaint.color = ARCH_C
            textPaint.alpha = 255
            textPaint.textSize = if (isMajor) 12.5f else 10.0f
            textPaint.typeface = if (isMajor) Typeface.DEFAULT_BOLD else Typeface.SANS_SERIF
            textPaint.letterSpacing = 0f
            canvas.drawText(
                displayNum.toString(),
                (153.0 * cos(a)).toFloat(),
                (153.0 * sin(a) + 3.8).toFloat(),
                textPaint
            )
        }
        drawBottomCurvedLabel(canvas, "ARCHONS", 136f, 9.5f, ARCH_C, 0.16f)

        // Normal-Mode Thin Watchmaker Gears (behind Chrones & Seconds rings)
        if (!state.inLeapChrone) {
            drawNormalWatchmakerGears(canvas, state.gearAngleDeg.toFloat())
        }

        // 2. CHRONES RING (1-10)
        fillPaint.color = Color.argb((0.26f * 255).toInt(), 12, 28, 20)
        canvas.drawCircle(0f, 0f, 122f, fillPaint)

        strokePaint.color = CHR_C
        strokePaint.alpha = 255
        strokePaint.strokeWidth = 1.8f
        strokePaint.pathEffect = null
        canvas.drawCircle(0f, 0f, 122f, strokePaint)

        strokePaint.strokeWidth = 1.0f
        strokePaint.pathEffect = DashPathEffect(floatArrayOf(2f, 3f), 0f)
        canvas.drawCircle(0f, 0f, 78f, strokePaint)
        strokePaint.pathEffect = null

        for (i in 0 until 10) {
            val a = (i * 36.0 - 90.0) * PI / 180.0
            strokePaint.color = CHR_C
            strokePaint.alpha = 255
            strokePaint.strokeWidth = 2.1f
            canvas.drawLine(
                (122.0 * cos(a)).toFloat(), (122.0 * sin(a)).toFloat(),
                (110.0 * cos(a)).toFloat(), (110.0 * sin(a)).toFloat(),
                strokePaint
            )
            strokePaint.strokeWidth = 0.9f
            for (k in 1 until 5) {
                val aSub = ((i + k / 5.0) * 36.0 - 90.0) * PI / 180.0
                canvas.drawLine(
                    (122.0 * cos(aSub)).toFloat(), (122.0 * sin(aSub)).toFloat(),
                    (116.0 * cos(aSub)).toFloat(), (116.0 * sin(aSub)).toFloat(),
                    strokePaint
                )
            }

            textPaint.color = CHR_C
            textPaint.alpha = 255
            textPaint.textSize = 10.5f
            textPaint.typeface = Typeface.DEFAULT_BOLD
            textPaint.letterSpacing = 0f
            val label = if (i == 0) "10" else i.toString()
            canvas.drawText(
                label,
                (99.0 * cos(a)).toFloat(),
                (99.0 * sin(a) + 3.5).toFloat(),
                textPaint
            )
        }
        drawBottomCurvedLabel(canvas, "CHRONES", 88f, 8.5f, CHR_C, 0.14f)

        // 3. SECONDS RING (1-355)
        fillPaint.color = Color.argb((0.94f * 255).toInt(), 8, 20, 14)
        canvas.drawCircle(0f, 0f, 72f, fillPaint)

        strokePaint.color = DARK_BRONZE
        strokePaint.alpha = 255
        strokePaint.strokeWidth = 1.6f
        strokePaint.pathEffect = null
        canvas.drawCircle(0f, 0f, 72f, strokePaint)

        for (sec in 0 until 355) {
            val deg = (sec.toDouble() / 355.0) * 360.0
            val angDeg = deg - 90.0
            val a = angDeg * PI / 180.0
            val isFive = sec % 5 == 0
            val r2 = if (isFive) 66f else 69.2f
            strokePaint.color = if (isFive) SEC_C else SEC_MINOR_TICK
            strokePaint.alpha = 255
            strokePaint.strokeWidth = if (isFive) 1.15f else 0.45f
            canvas.drawLine(
                (72.0 * cos(a)).toFloat(), (72.0 * sin(a)).toFloat(),
                (r2 * cos(a)).toFloat(), (r2 * sin(a)).toFloat(),
                strokePaint
            )
            if (isFive) {
                val tr = 60.2
                val tx = (tr * cos(a)).toFloat()
                val ty = (tr * sin(a)).toFloat()
                val rot = (if (deg > 180.0) angDeg + 180.0 else angDeg).toFloat()
                textPaint.color = if (sec == 0) SEC_C else SEC_LABEL_NUM
                textPaint.alpha = 255
                textPaint.textSize = 3.3f
                textPaint.typeface = Typeface.DEFAULT_BOLD
                textPaint.letterSpacing = 0f
                val fm = textPaint.fontMetrics
                val centerOffset = -(fm.ascent + fm.descent) / 2f
                canvas.save()
                canvas.rotate(rot, tx, ty)
                canvas.drawText(if (sec == 0) "355" else sec.toString(), tx, ty + centerOffset, textPaint)
                canvas.restore()
            }
        }
        drawBottomCurvedLabel(canvas, "SECONDS", 45f, 7.8f, SEC_C, 0.12f)

        // Recess Veil & Lock Halo (visible in Leap Chrone)
        if (state.inLeapChrone) {
            val veilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = RadialGradient(
                    0f, 0f, 183f,
                    intArrayOf(
                        Color.argb(0, 18, 7, 4),
                        Color.argb((0.08f * 255).toInt(), 18, 7, 4),
                        Color.argb((0.42f * 255).toInt(), 13, 4, 2)
                    ),
                    floatArrayOf(0f, 0.38f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(0f, 0f, 183f, veilPaint)

            strokePaint.color = ACCENT_GOLD
            strokePaint.alpha = (0.92f * 255).toInt()
            strokePaint.strokeWidth = 2.0f
            canvas.drawCircle(0f, 0f, 190f, strokePaint)
        }

        // DIGITAL SECONDS DISPLAY
        val digiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = 18f
            letterSpacing = 0.22f
            color = if (state.inLeapChrone) LEAP_C else SEC_C
        }
        canvas.save()
        if (state.inLeapChrone) {
            canvas.scale(1.12f, 1.12f, 0f, 26f)
        }
        canvas.drawText(state.displaySecond.toString().padStart(3, '0'), 2f, 32f, digiPaint)
        canvas.restore()

        // HANDS
        val smoothSecsMain = if (state.inLeapChrone) 0.0 else state.mainWholeSecs.toDouble()
        val angleA = if (state.inLeapChrone) 0f else ((smoothSecsMain / MartianTime.SOL_BASE) * 360.0).toFloat()
        val angleC = if (state.inLeapChrone) 0f else (((smoothSecsMain % MartianTime.ARCHON) / MartianTime.ARCHON) * 360.0).toFloat()
        val angleS = if (state.inLeapChrone) 0f else (((smoothSecsMain % MartianTime.CHRONE) / MartianTime.CHRONE) * 360.0).toFloat()

        // Archon Hand
        canvas.save()
        canvas.rotate(angleA)
        strokePaint.color = ARCH_C
        strokePaint.alpha = 255
        strokePaint.strokeWidth = 2.2f
        strokePaint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(0f, 18f, 0f, -162f, strokePaint)
        fillPaint.color = ARCH_C
        canvas.drawCircle(0f, 0f, 3f, fillPaint)
        canvas.restore()

        // Chrone Hand
        canvas.save()
        canvas.rotate(angleC)
        strokePaint.color = CHR_C
        strokePaint.alpha = 255
        strokePaint.strokeWidth = 1.8f
        strokePaint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(0f, 14f, 0f, -106f, strokePaint)
        fillPaint.color = CHR_C
        canvas.drawCircle(0f, 0f, 2.5f, fillPaint)
        canvas.restore()

        // Second Hand
        canvas.save()
        canvas.rotate(angleS)
        strokePaint.color = SEC_C
        strokePaint.alpha = 255
        strokePaint.strokeWidth = 1.4f
        strokePaint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(0f, 12f, 0f, -64f, strokePaint)
        fillPaint.color = SEC_C
        canvas.drawCircle(0f, 0f, 2f, fillPaint)
        canvas.restore()

        // Center Cap
        fillPaint.color = CENTER_CAP_FILL
        canvas.drawCircle(0f, 0f, 6.5f, fillPaint)
        strokePaint.color = CHR_C
        strokePaint.alpha = 255
        strokePaint.strokeWidth = 2.0f
        strokePaint.strokeCap = Paint.Cap.BUTT
        canvas.drawCircle(0f, 0f, 6.5f, strokePaint)
        fillPaint.color = SEC_C
        canvas.drawCircle(0f, 0f, 2.5f, fillPaint)
    }

    private fun drawNormalWatchmakerGears(canvas: Canvas, gearAngleDeg: Float) {
        // 60T Coaxial Chapter Ring (rTip = 76.4, rRoot = 73.6)
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = ACCENT_GOLD
            alpha = (0.42f * 255).toInt()
            strokeWidth = 0.52f
            strokeJoin = Paint.Join.ROUND
        }
        canvas.save()
        canvas.rotate(gearAngleDeg * 0.25f)
        canvas.drawPath(buildInvoluteGearPath(60, 76.4f, 73.6f, 0.28f, 0.22f), ringPaint)
        canvas.restore()

        for (spec in normalClockTrain) {
            drawSkeletonGear(canvas, spec, gearAngleDeg, isNormalThin = true)
        }
    }

    private fun drawInnerLeapGears(canvas: Canvas, gearAngleDeg: Float) {
        canvas.save()
        canvas.scale(0.92f, 0.92f)
        for (idx in innerLeapTrain.indices.reversed()) {
            drawSkeletonGear(canvas, innerLeapTrain[idx], gearAngleDeg, isNormalThin = false)
        }
        canvas.restore()
    }

    private fun drawEpicyclicChannelGears(canvas: Canvas, gearAngleDeg: Float) {
        canvas.save()
        canvas.scale(0.955f, 0.955f)

        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
        }

        // B1. Inner 60T Sun Gear Ring
        canvas.save()
        canvas.rotate(gearAngleDeg * -0.36f)
        p.color = ACCENT_GOLD
        p.alpha = (0.86f * 255).toInt()
        p.strokeWidth = 0.95f
        canvas.drawPath(buildInvoluteGearPath(60, 124.8f, 121.4f, 0.30f, 0.25f), p)
        p.color = BRIGHT_BRASS
        p.alpha = (0.68f * 255).toInt()
        p.strokeWidth = 0.68f
        canvas.drawCircle(0f, 0f, 120.2f, p)
        canvas.restore()

        // B2. Outer 76T Annulus Carrier Ring
        canvas.save()
        canvas.rotate(gearAngleDeg * 0.2842f)
        p.color = BRIGHT_BRASS
        p.alpha = (0.88f * 255).toInt()
        p.strokeWidth = 1.0f
        canvas.drawPath(buildInvoluteGearPath(76, 150.6f, 154.0f, 0.30f, 0.25f), p)
        p.color = ACCENT_GOLD
        p.alpha = (0.62f * 255).toInt()
        p.strokeWidth = 0.65f
        canvas.drawCircle(0f, 0f, 154.8f, p)
        canvas.restore()

        // C. 8 Symmetrical 3-Gear Planetary Bridge Stations
        for (sIdx in 0 until 8) {
            val deg0 = sIdx * 45.0 - 90.0
            val rad0 = deg0 * PI / 180.0
            val px = (137.7 * cos(rad0)).toFloat()
            val py = (137.7 * sin(rad0)).toFloat()

            val radIn = (deg0 + 9.60) * PI / 180.0
            val ix = (132.8 * cos(radIn)).toFloat()
            val iy = (132.8 * sin(radIn)).toFloat()

            val radOut = (deg0 - 9.25) * PI / 180.0
            val ox = (142.8 * cos(radOut)).toFloat()
            val oy = (142.8 * sin(radOut)).toFloat()

            val phiPlanet = (((deg0 + 180.0) + (60.0 * deg0 - 180.0) / 16.0) % 22.5).toFloat()
            val alphaPI = atan2((iy - py).toDouble(), (ix - px).toDouble()) * 180.0 / PI
            val phiIn = (((alphaPI + 180.0) + (16.0 * (alphaPI - phiPlanet) - 180.0) / 10.0) % 36.0).toFloat()
            val alphaPO = atan2((oy - py).toDouble(), (ox - px).toDouble()) * 180.0 / PI
            val phiOut = (((alphaPO + 180.0) + (16.0 * (alphaPO - phiPlanet) - 180.0) / 10.0) % 36.0).toFloat()

            drawSkeletonGear(
                canvas,
                GearSpec(ix, iy, 10, 10.1f, 7.5f, 3, strokeWidth = 0.98f, opacity = 0.90f, bright = true, speedRatio = -2.16f, phase = phiIn),
                gearAngleDeg, isNormalThin = false
            )
            drawSkeletonGear(
                canvas,
                GearSpec(ox, oy, 10, 10.1f, 7.5f, 4, strokeWidth = 0.98f, opacity = 0.88f, bright = false, speedRatio = -2.16f, phase = phiOut),
                gearAngleDeg, isNormalThin = false
            )
            drawSkeletonGear(
                canvas,
                GearSpec(
                    px, py, 16, 16.1f, 13.1f, 5, 8, 6.6f, 4.8f,
                    type = if (sIdx % 2 == 1) GearType.CROWN else GearType.INVOLUTE,
                    strokeWidth = 1.12f, opacity = 0.95f, bright = (sIdx % 2 == 0),
                    speedRatio = 1.35f, phase = phiPlanet
                ),
                gearAngleDeg, isNormalThin = false
            )
        }

        canvas.restore()
    }

    private fun drawSkeletonGear(
        canvas: Canvas,
        spec: GearSpec,
        gearAngleDeg: Float,
        isNormalThin: Boolean
    ) {
        val goldStroke = if (spec.bright) BRIGHT_BRASS else ACCENT_GOLD
        val sw = spec.strokeWidth
        val op = spec.opacity
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
        }

        canvas.save()
        canvas.translate(spec.cx, spec.cy)
        canvas.rotate(spec.phase + gearAngleDeg * spec.speedRatio)

        // 1. Outer tooth profile
        val toothPath = when (spec.type) {
            GearType.ESCAPE -> buildEscapeWheelPath(spec.teeth, spec.rTip, spec.rRoot)
            GearType.CROWN -> buildInvoluteGearPath(
                spec.teeth, spec.rTip, spec.rRoot,
                if (isNormalThin) 0.40f else 0.42f,
                if (isNormalThin) 0.32f else 0.34f
            )
            GearType.INVOLUTE -> buildInvoluteGearPath(
                spec.teeth, spec.rTip, spec.rRoot,
                if (isNormalThin) 0.28f else 0.30f,
                if (isNormalThin) 0.22f else 0.24f
            )
        }
        p.color = goldStroke
        p.alpha = (op * 255).toInt()
        p.strokeWidth = sw
        p.pathEffect = null
        canvas.drawPath(toothPath, p)

        // 2. Pitch circle
        val rPitch = 0.5f * (spec.rTip + spec.rRoot)
        p.color = BRIGHT_BRASS
        p.alpha = ((if (isNormalThin) op * 0.45f else 0.24f) * 255).toInt()
        p.strokeWidth = if (isNormalThin) 0.36f else 0.45f
        canvas.drawCircle(0f, 0f, rPitch, p)

        // 3. Rim & Skeleton spokes
        val rRim = spec.rRoot - (spec.rTip - spec.rRoot) * (if (isNormalThin) 0.72f else 0.75f)
        val rHub = max(if (isNormalThin) 2.4f else 2.6f, rRim * (if (isNormalThin) 0.25f else 0.26f))

        if (spec.type == GearType.CROWN) {
            p.color = BRIGHT_BRASS
            p.alpha = (op * (if (isNormalThin) 0.75f else 0.72f) * 255).toInt()
            p.strokeWidth = sw * (if (isNormalThin) 0.72f else 0.75f)
            p.pathEffect = DashPathEffect(if (isNormalThin) floatArrayOf(2.0f, 1.6f) else floatArrayOf(2.2f, 1.8f), 0f)
            canvas.drawCircle(0f, 0f, rRim * 0.90f, p)
            p.pathEffect = null
        }

        if (spec.spokes > 0 && rRim > rHub + (if (isNormalThin) 2.0f else 2.2f)) {
            p.color = goldStroke
            p.alpha = (op * (if (isNormalThin) 0.88f else 0.90f) * 255).toInt()
            p.strokeWidth = sw * (if (isNormalThin) 0.78f else 0.82f)
            canvas.drawPath(buildSkeletonSpokesPath(spec.spokes, rHub, rRim, 0.14f), p)
        } else {
            p.color = goldStroke
            p.alpha = (op * 0.85f * 255).toInt()
            p.strokeWidth = sw * 0.80f
            canvas.drawCircle(0f, 0f, rRim, p)
        }

        // 4. Inner coaxial pinion
        if (spec.innerTeeth > 0 && spec.innerRTip > 0f) {
            p.color = BRIGHT_BRASS
            p.alpha = (op * (if (isNormalThin) 0.82f else 0.85f) * 255).toInt()
            p.strokeWidth = sw * (if (isNormalThin) 0.78f else 0.85f)
            canvas.drawPath(
                buildInvoluteGearPath(
                    spec.innerTeeth, spec.innerRTip, spec.innerRRoot,
                    if (isNormalThin) 0.30f else 0.32f,
                    if (isNormalThin) 0.22f else 0.24f
                ),
                p
            )
        }

        // 5. Center jewel bearing
        p.color = BRIGHT_BRASS
        p.alpha = ((if (isNormalThin) op * 0.90f else 0.90f) * 255).toInt()
        p.strokeWidth = sw * (if (isNormalThin) 0.80f else 0.85f)
        canvas.drawCircle(0f, 0f, rHub * (if (isNormalThin) 0.52f else 0.55f), p)

        p.color = goldStroke
        p.alpha = (op * 255).toInt()
        p.strokeWidth = if (isNormalThin) 0.50f else 0.70f
        canvas.drawCircle(0f, 0f, if (isNormalThin) 1.0f else 1.2f, p)

        canvas.restore()
    }

    private fun drawLeapChroneRing(canvas: Canvas, state: MartianTime.MartianState) {
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }

        // Dark annular track
        strokePaint.color = Color.argb((0.82f * 255).toInt(), 24, 10, 6)
        strokePaint.strokeWidth = LEAP_R_OUTER - LEAP_R_INNER
        strokePaint.pathEffect = null
        canvas.drawCircle(0f, 0f, (LEAP_R_OUTER + LEAP_R_INNER) / 2f, strokePaint)

        // Inner dashed border
        strokePaint.color = LEAP_C
        strokePaint.alpha = (0.75f * 255).toInt()
        strokePaint.strokeWidth = 1.2f
        strokePaint.pathEffect = DashPathEffect(floatArrayOf(3f, 3f), 0f)
        canvas.drawCircle(0f, 0f, LEAP_R_INNER, strokePaint)
        strokePaint.pathEffect = null

        // Outer border
        strokePaint.color = LEAP_C
        strokePaint.alpha = (0.55f * 255).toInt()
        strokePaint.strokeWidth = 2.2f
        canvas.drawCircle(0f, 0f, LEAP_R_OUTER, strokePaint)

        // 355 Ticks & 5-sec radial numbers
        for (sec in 0 until 355) {
            val deg = (sec.toDouble() / 355.0) * 360.0
            val angDeg = deg - 90.0
            val a = angDeg * PI / 180.0
            val isFive = sec % 5 == 0
            val r2 = if (isFive) 182.5f else 186.5f
            strokePaint.color = if (isFive) LEAP_C else LEAP_MINOR_TICK
            strokePaint.alpha = 255
            strokePaint.strokeWidth = if (isFive) 1.35f else 0.55f
            canvas.drawLine(
                (LEAP_R_OUTER * cos(a)).toFloat(), (LEAP_R_OUTER * sin(a)).toFloat(),
                (r2 * cos(a)).toFloat(), (r2 * sin(a)).toFloat(),
                strokePaint
            )
            if (isFive) {
                val tr = 174.0
                val tx = (tr * cos(a)).toFloat()
                val ty = (tr * sin(a)).toFloat()
                val rot = (if (deg > 180.0) angDeg + 180.0 else angDeg).toFloat()
                textPaint.color = if (sec == 0) BRIGHT_BRASS else LEAP_LABEL_NUM
                textPaint.alpha = 255
                textPaint.textSize = 4.8f
                val fm = textPaint.fontMetrics
                val centerOffset = -(fm.ascent + fm.descent) / 2f
                canvas.save()
                canvas.rotate(rot, tx, ty)
                canvas.drawText(if (sec == 0) "355" else sec.toString(), tx, ty + centerOffset, textPaint)
                canvas.restore()
            }
        }

        drawBottomCurvedLabel(canvas, "LEAP CHRONE · 355 S", 159.5f, 8.0f, LEAP_C, 0.16f)

        // Progress Trail
        strokePaint.color = LEAP_C
        strokePaint.alpha = 255
        strokePaint.strokeWidth = 3.6f
        strokePaint.strokeCap = Paint.Cap.ROUND
        val leapRect = RectF(-LEAP_R_OUTER, -LEAP_R_OUTER, LEAP_R_OUTER, LEAP_R_OUTER)
        canvas.drawArc(leapRect, -90f, (state.leapProgress * 360.0).toFloat(), false, strokePaint)
        strokePaint.strokeCap = Paint.Cap.BUTT

        // Glowing Leap Orb
        canvas.save()
        canvas.rotate((state.leapProgress * 360.0).toFloat())
        fillPaint.color = Color.argb((0.28f * 255).toInt(), 245, 217, 150)
        canvas.drawCircle(0f, -LEAP_R_OUTER, 10.5f, fillPaint)
        fillPaint.color = LEAP_C
        canvas.drawCircle(0f, -LEAP_R_OUTER, 5.8f, fillPaint)
        fillPaint.color = LEAP_ORB_HI
        fillPaint.alpha = (0.85f * 255).toInt()
        canvas.drawCircle(-1.8f, -LEAP_R_OUTER - 1.8f, 2.2f, fillPaint)
        canvas.restore()
    }

    private fun drawSolarRim(canvas: Canvas, state: MartianTime.MartianState) {
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        val rimRect = RectF(-SOLAR_R_OUT, -SOLAR_R_OUT, SOLAR_R_OUT, SOLAR_R_OUT)

        // Top Day Arc (golden, 180° -> 360°)
        strokePaint.color = ACCENT_GOLD
        strokePaint.alpha = (0.90f * 255).toInt()
        strokePaint.strokeWidth = 1.6f
        canvas.drawArc(rimRect, 180f, 180f, false, strokePaint)

        // Bottom Night Arc (emerald-green, 0° -> 180°)
        strokePaint.color = ARCH_C
        strokePaint.alpha = (0.82f * 255).toInt()
        strokePaint.strokeWidth = 1.6f
        canvas.drawArc(rimRect, 0f, 180f, false, strokePaint)

        // Inward 15° angular ticks & elevation labels
        for (deg in 0 until 360 step 15) {
            val rad = (deg - 90.0) * PI / 180.0
            val isCardinal = deg % 90 == 0
            val isMajor30 = deg % 30 == 0
            val is45 = deg % 45 == 0 && !isCardinal
            val is15or75 = !isCardinal && !isMajor30 && !is45
            val isDay = deg < 90 || deg > 270
            val tickLen = when {
                isCardinal -> 9.5f
                isMajor30 -> 6.5f
                is45 -> 5.8f
                else -> 4.2f
            }
            val rInner = SOLAR_R_OUT - tickLen
            val col = if (isCardinal) {
                if (deg == 180) NIGHT_GREEN else BRIGHT_BRASS
            } else {
                if (isDay) BRIGHT_BRASS else NIGHT_GREEN
            }

            strokePaint.color = col
            strokePaint.alpha = ((if (isCardinal) 0.95f else if (isMajor30 || is45) 0.82f else 0.62f) * 255).toInt()
            strokePaint.strokeWidth = if (isCardinal) 1.6f else if (isMajor30 || is45) 1.1f else 0.75f
            canvas.drawLine(
                (SOLAR_R_OUT * cos(rad)).toFloat(), (SOLAR_R_OUT * sin(rad)).toFloat(),
                (rInner * cos(rad)).toFloat(), (rInner * sin(rad)).toFloat(),
                strokePaint
            )

            if (!isCardinal) {
                val distFromTop = if (deg <= 180) deg else 360 - deg
                val elevAngle = 90 - distFromTop
                val angLabel = "${if (elevAngle > 0) "+" else ""}${elevAngle}°"
                val rAng = if (is15or75) 203.8 else 202.5
                val ax = (rAng * cos(rad)).toFloat()
                val ay = (rAng * sin(rad)).toFloat()
                val rot = (if (deg in 91..269) deg + 180 else deg).toFloat()

                textPaint.color = if (isDay) BRIGHT_BRASS else NIGHT_GREEN
                textPaint.alpha = ((if (is15or75) 0.68f else if (is45) 0.78f else 0.90f) * 255).toInt()
                textPaint.textSize = if (is15or75) 5.2f else if (is45) 5.8f else 6.3f
                textPaint.typeface = if (isMajor30) Typeface.DEFAULT_BOLD else Typeface.SANS_SERIF
                textPaint.letterSpacing = 0f
                val fm = textPaint.fontMetrics
                val centerOffset = -(fm.ascent + fm.descent) / 2f

                canvas.save()
                canvas.rotate(rot, ax, ay)
                canvas.drawText(angLabel, ax, ay + centerOffset, textPaint)
                canvas.restore()
            }
        }

        // Chrone Sol / Leap Chrone rim segment
        if (state.isChroneSol || state.inLeapChrone) {
            val d0 = MartianTime.calcSolarState(MartianTime.SOL_BASE.toDouble(), state.solLengthSecs, state.solNumber).rimDeg
            val d1Raw = MartianTime.calcSolarState((MartianTime.SOL_BASE + MartianTime.CHRONE).toDouble(), state.solLengthSecs, state.solNumber).rimDeg
            val d1 = if (abs(d1Raw - 180.0) < 0.08) 180.0 else d1Raw
            var sweep = d1 - d0
            if (sweep < 0.0) sweep += 360.0

            val col = if (state.inLeapChrone) BRIGHT_BRASS else LEAP_C
            val alphaInt = ((if (state.inLeapChrone) 1.0f else 0.86f) * 255).toInt()

            strokePaint.color = col
            strokePaint.alpha = alphaInt
            strokePaint.strokeWidth = 3.0f
            canvas.drawArc(rimRect, (d0 - 90.0).toFloat(), sweep.toFloat(), false, strokePaint)

            val r0 = (d0 - 90.0) * PI / 180.0
            val r1 = (d1 - 90.0) * PI / 180.0
            strokePaint.strokeWidth = 1.3f
            canvas.drawLine(
                (SOLAR_R_OUT * cos(r0)).toFloat(), (SOLAR_R_OUT * sin(r0)).toFloat(),
                ((SOLAR_R_OUT - 6.5f) * cos(r0)).toFloat(), ((SOLAR_R_OUT - 6.5f) * sin(r0)).toFloat(),
                strokePaint
            )

            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = col
                alpha = alphaInt
            }
            canvas.drawCircle((SOLAR_R_OUT * cos(r1)).toFloat(), (SOLAR_R_OUT * sin(r1)).toFloat(), 2.0f, dotPaint)
        }

        // 4 Cardinal Equatorial Labels inside the rim (r = 201.5)
        data class Cardinal(val deg: Int, val label: String, val col: Int, val rot: Float)
        val cardinals = listOf(
            Cardinal(0, "NOON +90°", BRIGHT_BRASS, 0f),
            Cardinal(90, "SUNSET 0°", ACCENT_GOLD, 90f),
            Cardinal(180, "MIDNIGHT -90°", NIGHT_GREEN, 0f),
            Cardinal(270, "SUNRISE 0°", ACCENT_GOLD, -90f)
        )
        textPaint.textSize = 6.5f
        textPaint.typeface = Typeface.DEFAULT_BOLD
        textPaint.letterSpacing = 0.08f
        val fm = textPaint.fontMetrics
        val centerOffset = -(fm.ascent + fm.descent) / 2f

        for (c in cardinals) {
            val rad = (c.deg - 90.0) * PI / 180.0
            val tx = (201.5 * cos(rad)).toFloat()
            val ty = (201.5 * sin(rad)).toFloat()
            textPaint.color = c.col
            textPaint.alpha = (0.96f * 255).toInt()
            canvas.save()
            if (c.rot != 0f) canvas.rotate(c.rot, tx, ty)
            canvas.drawText(c.label, tx, ty + centerOffset, textPaint)
            canvas.restore()
        }
    }

    private fun drawSolarOrb(canvas: Canvas, state: MartianTime.MartianState) {
        val rimDeg = state.solarState.rimDeg
        val isDay = rimDeg >= 270.0 || rimDeg <= 90.0
        val dayStyle = isDay && !state.inLeapChrone

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (dayStyle) Color.argb((0.42f * 255).toInt(), 224, 178, 90)
            else Color.argb((0.34f * 255).toInt(), 59, 191, 119)
        }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.0f
            color = if (dayStyle) BRIGHT_BRASS else NIGHT_GREEN
            alpha = (0.85f * 255).toInt()
        }
        val coreFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (dayStyle) BRIGHT_BRASS else ARCH_C
        }
        val coreStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.1f
            color = SUN_CORE_STROKE
        }

        canvas.save()
        canvas.rotate(rimDeg.toFloat())
        canvas.drawCircle(0f, -SOLAR_R_OUT, 8.0f, haloPaint)
        canvas.drawCircle(0f, -SOLAR_R_OUT, 5.8f, ringPaint)
        canvas.drawCircle(0f, -SOLAR_R_OUT, 3.9f, coreFill)
        canvas.drawCircle(0f, -SOLAR_R_OUT, 3.9f, coreStroke)
        canvas.restore()
    }

    private fun drawBottomCurvedLabel(
        canvas: Canvas,
        text: String,
        radius: Float,
        textSize: Float,
        color: Int,
        letterSpacing: Float
    ) {
        val arcPath = Path().apply {
            addArc(RectF(-radius, -radius, radius, radius), 180f, -180f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = textSize
            this.typeface = Typeface.DEFAULT_BOLD
            this.textAlign = Paint.Align.CENTER
            this.letterSpacing = letterSpacing
        }
        canvas.drawTextOnPath(text, arcPath, 0f, 0f, paint)
    }

    // Exact involute gear path matching qInvoluteD() in index.html
    private fun buildInvoluteGearPath(
        teeth: Int,
        rTip: Float,
        rRoot: Float,
        tipRatio: Float = 0.32f,
        rootRatio: Float = 0.26f
    ): Path {
        val path = Path()
        val step = (2.0 * PI) / teeth
        for (i in 0 until teeth) {
            val aC = i * step
            val aRL = aC - step * (0.5 - rootRatio * 0.5)
            val aTL = aC - step * (tipRatio * 0.5)
            val aTR = aC + step * (tipRatio * 0.5)
            val aRR = aC + step * (0.5 - rootRatio * 0.5)

            val x0 = (rRoot * cos(aRL)).toFloat()
            val y0 = (rRoot * sin(aRL)).toFloat()
            val x1 = (rTip * cos(aTL)).toFloat()
            val y1 = (rTip * sin(aTL)).toFloat()
            val x2 = (rTip * cos(aTR)).toFloat()
            val y2 = (rTip * sin(aTR)).toFloat()
            val x3 = (rRoot * cos(aRR)).toFloat()
            val y3 = (rRoot * sin(aRR)).toFloat()

            if (i == 0) path.moveTo(x0, y0) else path.lineTo(x0, y0)
            path.lineTo(x1, y1)
            path.lineTo(x2, y2)
            path.lineTo(x3, y3)
        }
        path.close()
        return path
    }

    // Exact club/wolf escape wheel path matching buildEscapeWheelPath() in index.html
    private fun buildEscapeWheelPath(teeth: Int, rTip: Float, rRoot: Float): Path {
        val path = Path()
        val step = (2.0 * PI) / teeth
        for (i in 0 until teeth) {
            val aBase = i * step
            val aLead = aBase + step * 0.36
            val aClub = aBase + step * 0.48
            val aTrail = aBase + step * 0.60

            val x0 = (rRoot * cos(aBase)).toFloat()
            val y0 = (rRoot * sin(aBase)).toFloat()
            val x1 = (rTip * cos(aLead)).toFloat()
            val y1 = (rTip * sin(aLead)).toFloat()
            val x2 = ((rTip - 0.6f) * cos(aClub)).toFloat()
            val y2 = ((rTip - 0.6f) * sin(aClub)).toFloat()
            val x3 = (rRoot * cos(aTrail)).toFloat()
            val y3 = (rRoot * sin(aTrail)).toFloat()

            if (i == 0) path.moveTo(x0, y0) else path.lineTo(x0, y0)
            path.lineTo(x1, y1)
            path.lineTo(x2, y2)
            path.lineTo(x3, y3)
        }
        path.close()
        return path
    }

    // Exact skeleton spoke cutouts matching qSpokesD() in index.html
    private fun buildSkeletonSpokesPath(
        spokes: Int,
        rInner: Float,
        rOuter: Float,
        gapRatio: Float = 0.14f
    ): Path {
        val path = Path()
        val step = (2.0 * PI) / spokes
        val gap = step * gapRatio
        val outerRect = RectF(-rOuter, -rOuter, rOuter, rOuter)
        val innerRect = RectF(-rInner, -rInner, rInner, rInner)

        for (s in 0 until spokes) {
            val a0 = s * step + gap
            val a1 = (s + 1) * step - gap
            if (a1 <= a0) continue

            val deg0 = (a0 * 180.0 / PI).toFloat()
            val sweep = ((a1 - a0) * 180.0 / PI).toFloat()

            val x1 = (rInner * cos(a0)).toFloat()
            val y1 = (rInner * sin(a0)).toFloat()
            val x2 = (rOuter * cos(a0)).toFloat()
            val y2 = (rOuter * sin(a0)).toFloat()
            val x4 = (rInner * cos(a1)).toFloat()
            val y4 = (rInner * sin(a1)).toFloat()

            path.moveTo(x1, y1)
            path.lineTo(x2, y2)
            path.arcTo(outerRect, deg0, sweep, false)
            path.lineTo(x4, y4)
            path.arcTo(innerRect, deg0 + sweep, -sweep, false)
            path.close()
        }
        return path
    }
}
