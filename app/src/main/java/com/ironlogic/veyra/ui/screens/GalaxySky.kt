package com.ironlogic.veyra.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.ironlogic.veyra.util.GalaxyCamera
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A soft round light, drawn once and then stamped as often as needed. */
internal fun glowSprite(color: Int, core: Boolean): Bitmap {
    val side = 128
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val clear = color and 0x00FFFFFF
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = RadialGradient(
        side / 2f, side / 2f, side / 2f,
        if (core) {
            intArrayOf(-1, color, clear or 0x55000000, clear)
        } else {
            intArrayOf(color, clear or 0x70000000, clear or 0x22000000, clear)
        },
        floatArrayOf(0f, if (core) 0.18f else 0.3f, if (core) 0.45f else 0.6f, 1f),
        Shader.TileMode.CLAMP,
    )
    Canvas(bitmap).drawCircle(side / 2f, side / 2f, side / 2f, paint)
    return bitmap
}

/** Stamps sprites so that light adds up where it overlaps. */
internal class Stamp {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    private val box = RectF()

    fun draw(canvas: Canvas, sprite: Bitmap, x: Float, y: Float, radius: Float, alpha: Float) {
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        box.set(x - radius, y - radius, x + radius, y + radius)
        canvas.drawBitmap(sprite, null, box, paint)
    }
}

/**
 * Everything behind the library: far stars, coloured clouds and the spiral arms of dust that turn
 * around a bright heart. None of it means anything; it is there to feel like space.
 */
internal class GalaxySky(private val radius: Float) {
    private val random = Random(7)

    /** Directions of the far stars; they only turn with the camera and never get closer. */
    private val far = FloatArray(FAR * 3).also { out ->
        for (i in 0 until FAR) {
            val y = random.nextFloat() * 2f - 1f
            val a = random.nextFloat() * 2f * PI.toFloat()
            val r = sqrt(max(0f, 1f - y * y))
            out[i * 3] = r * cos(a)
            out[i * 3 + 1] = y
            out[i * 3 + 2] = r * sin(a)
        }
    }

    // Dust: distance from the middle, starting angle and height of every grain.
    private val dustR = FloatArray(DUST)
    private val dustA = FloatArray(DUST)
    private val dustY = FloatArray(DUST)

    init {
        for (i in 0 until DUST) {
            val t = random.nextFloat().pow(0.75f)
            val r = radius * (0.04f + 1.35f * t)
            val arm = (i % ARMS) * 2f * PI.toFloat() / ARMS
            // A logarithmic spiral, blurred more towards the middle.
            val wind = ln(0.04f + t) * 2.4f
            val blur = random.nextGaussian().toFloat() * (0.34f - 0.18f * t)
            dustR[i] = r
            dustA[i] = arm + wind + blur
            // A thicker, tilted dust disk gives the spiral visible depth instead of a flat line.
            dustY[i] = random.nextGaussian().toFloat() * radius * 0.12f * (1.35f - t)
        }
    }

    private val farPoints = Array(3) { FloatArray(FAR * 2) }
    private val dustPoints = Array(BANDS * 2) { FloatArray(DUST * 2) }
    private val farCount = IntArray(3)
    private val dustCount = IntArray(BANDS * 2)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val spot = FloatArray(3)
    private val cloud = listOf(
        0xFF4B2E9B, 0xFF0E5A8A, 0xFF8A2A6E, 0xFF1D3F91,
        0xFF3D78A8, 0xFF6A2B92, 0xFFB23D83, 0xFF285B9D,
    ).map { glowSprite(it.toInt(), false) }
    private val heart = glowSprite(0xFFFFC98A.toInt(), false)
    private val haze = glowSprite(0xFF7A5CFF.toInt(), false)
    private val armPath = Path()
    private val armGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val armCore = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }

    fun draw(
        canvas: Canvas,
        stamp: Stamp,
        camera: GalaxyCamera,
        time: Float,
        width: Float,
        height: Float,
        focal: Float,
        density: Float,
    ) {
        canvas.drawColor(0xFF03040C.toInt())
        val midX = width / 2f
        val midY = height / 2f
        val big = max(width, height)

        // Clouds drift a little as you turn, which makes them feel far away.
        cloud.forEachIndexed { i, sprite ->
            val a = i * 1.7f - camera.yaw * 0.5f
            stamp.draw(
                canvas, sprite,
                midX + cos(a) * width * 0.38f,
                midY + sin(a * 1.3f) * height * 0.3f - (camera.pitch - 0.6f) * height * 0.2f,
                big * (0.34f + 0.09f * sin(time * 0.12f + i * 1.7f)),
                0.48f,
            )
        }

        drawFar(canvas, camera, time, midX, midY, big, density)
        drawSpiralArms(canvas, camera, time, focal, midX, midY, density)

        if (camera.project(0f, 0f, 0f, focal, midX, midY, spot)) {
            val s = spot[2]
            fun core(sprite: Bitmap, size: Float, alpha: Float) {
                // Zoomed right in, the core dims so the stars stay readable.
                val r = radius * size * s
                val most = big * size
                stamp.draw(canvas, sprite, spot[0], spot[1], min(r, most), alpha * min(1f, most * 1.5f / r))
            }
            core(haze, 0.95f, 0.62f)
            core(heart, 0.34f, 0.72f)
            core(heart, 0.13f, 0.95f)
        }

        dustCount.fill(0)
        for (i in 0 until DUST) {
            val r = dustR[i]
            // Same speed as the arms: any difference winds the spiral into plain rings.
            val a = dustA[i] + time * SPIN
            if (!camera.project(r * cos(a), dustY[i], r * sin(a), focal, midX, midY, spot)) continue
            if (spot[0] < 0f || spot[0] > width || spot[1] < 0f || spot[1] > height) continue
            val band = ((r / (radius * 1.4f)) * BANDS).toInt().coerceIn(0, BANDS - 1) * 2 + (i and 1)
            val at = dustCount[band]
            dustPoints[band][at] = spot[0]
            dustPoints[band][at + 1] = spot[1]
            dustCount[band] = at + 2
        }
        for (band in dustPoints.indices) {
            val twinkle = 0.85f + 0.15f * sin(time * 1.3f + band * 2.1f)
            dot.color = COLOURS[band / 2]
            dot.alpha = ((if (band % 2 == 0) 175 else 105) * twinkle).toInt()
            dot.strokeWidth = density * if (band % 2 == 0) 1.7f else 3.2f
            canvas.drawPoints(dustPoints[band], 0, dustCount[band], dot)
        }
    }

    private fun drawSpiralArms(
        canvas: Canvas,
        camera: GalaxyCamera,
        time: Float,
        focal: Float,
        midX: Float,
        midY: Float,
        density: Float,
    ) {
        // Long luminous arms make the spiral readable as a galaxy, not a flat scatter plot.
        for (arm in 0 until 3) {
            armPath.reset()
            var started = false
            for (step in 0..160) {
                val t = step / 160f
                val r = radius * (0.045f + 1.24f * t)
                val angle = arm * (2f * PI.toFloat() / 3f) +
                    ln(0.045f + t) * 2.4f + time * SPIN
                val y = sin(t * PI.toFloat() * 2.6f + arm) * radius * 0.045f
                if (camera.project(
                        r * cos(angle), y, r * sin(angle),
                        focal, midX, midY, spot,
                    ) && spot[2] < 12f
                ) {
                    if (started) armPath.lineTo(spot[0], spot[1])
                    else {
                        armPath.moveTo(spot[0], spot[1])
                        started = true
                    }
                } else {
                    started = false
                }
            }

            armGlow.color = ARM_COLOURS[arm]
            armGlow.alpha = 34
            armGlow.strokeWidth = density * 17f
            canvas.drawPath(armPath, armGlow)

            armCore.color = ARM_COLOURS[arm]
            armCore.alpha = 62
            armCore.strokeWidth = density * 2.4f
            canvas.drawPath(armPath, armCore)
        }
    }

    private fun drawFar(
        canvas: Canvas, camera: GalaxyCamera, time: Float,
        midX: Float, midY: Float, big: Float, density: Float,
    ) {
        farCount.fill(0)
        val cy = cos(camera.yaw)
        val sy = sin(camera.yaw)
        val cp = cos(camera.pitch)
        val sp = sin(camera.pitch)
        for (i in 0 until FAR) {
            val x = far[i * 3]
            val y = far[i * 3 + 1]
            val z = far[i * 3 + 2]
            val rx = x * cy - z * sy
            val rz = x * sy + z * cy
            val up = rz * sp - y * cp
            val depth = rz * cp + y * sp
            if (depth < 0.25f) continue
            val kind = if (i % 23 == 0) 2 else if (i % 5 == 0) 1 else 0
            val at = farCount[kind]
            farPoints[kind][at] = midX + rx / depth * big * 0.7f
            farPoints[kind][at + 1] = midY - up / depth * big * 0.7f
            farCount[kind] = at + 2
        }
        for (kind in 0..2) {
            dot.color = if (kind == 2) 0xFFBFD4FF.toInt() else -1
            dot.alpha = when (kind) {
                0 -> 110
                1 -> (150 + 70 * sin(time * 1.7f)).toInt()
                else -> (200 + 55 * sin(time * 2.6f + 2f)).toInt()
            }
            dot.strokeWidth = density * (0.9f + kind * 0.7f)
            canvas.drawPoints(farPoints[kind], 0, farCount[kind], dot)
        }
    }

    private companion object {
        const val FAR = 1400
        const val DUST = 6200
        const val ARMS = 3
        const val BANDS = 4
        const val SPIN = 0.026f

        /** Warm at the heart, then violet, blue and pink towards the rim. */
        val COLOURS = intArrayOf(0xFFFFE2B8.toInt(), 0xFFB79CFF.toInt(), 0xFF6FB6FF.toInt(), 0xFFFF7FC3.toInt())
        val ARM_COLOURS = intArrayOf(0xFFB69BFF.toInt(), 0xFF68B8FF.toInt(), 0xFFFF82C7.toInt())
    }
}
