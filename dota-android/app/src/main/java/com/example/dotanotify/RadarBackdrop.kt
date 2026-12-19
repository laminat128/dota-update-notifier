package com.example.dotanotify

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable

/** A static, stylized battlefield, not a live minimap. */
internal class RadarBackdrop private constructor(
    private val light: Boolean,
    private val featured: Boolean,
    private val simLabel: String,
    private val winLabel: String,
    private val killsLabel: String,
    private val ancientLabel: String,
    private val destroyedLabel: String,
    private val resources: android.content.res.Resources,
) : Drawable() {
    private val wash = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val coolLight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(64f, 179f, 163f,
            if (light) 0x42618E82 else 0x5844AD98, 0x0044AD98, Shader.TileMode.CLAMP)
    }
    private val warmLight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(329f, 63f, 155f,
            if (light) 0x36AE7557 else 0x56D48161, 0x00D48161, Shader.TileMode.CLAMP)
    }
    // Broad banks and a diagonal river, with two opposing forts.
    private val radiant = polygon(27,65, 72,53, 105,62, 132,91, 156,101, 168,121,
        204,130, 212,150, 255,173, 260,190, 303,212, 283,231, 234,235, 190,226,
        146,242, 98,233, 68,215, 37,218, 19,189, 23,152, 8,124)
    private val dire = polygon(95,42, 127,28, 158,33, 190,16, 233,24, 269,13, 308,29,
        342,25, 379,51, 384,85, 370,109, 389,143, 369,182, 328,202, 291,187, 273,166,
        238,148, 230,129, 199,115, 188,96, 153,81, 135,59)
    private val forest = Path().apply {
        addPath(polygon(40,108, 65,91, 99,94, 121,110, 117,122, 85,127, 66,141, 43,133))
        addPath(polygon(124,159, 144,140, 180,145, 203,164, 196,183, 166,189, 143,177))
        addPath(polygon(181,204, 206,185, 241,187, 263,207, 238,217, 208,221))
        addPath(polygon(163,52, 198,37, 238,43, 251,55, 233,73, 198,72, 179,67))
        addPath(polygon(243,95, 278,76, 297,90, 296,108, 314,124, 291,141, 263,129))
        addPath(polygon(311,152, 343,126, 368,142, 357,164, 330,179))
    }
    private val shore = Path().apply {
        moveTo(89f, 44f)
        cubicTo(147f, 65f, 136f, 86f, 184f, 99f)
        cubicTo(213f, 107f, 197f, 125f, 240f, 138f)
        cubicTo(258f, 146f, 253f, 166f, 289f, 179f)
        cubicTo(308f, 186f, 313f, 207f, 356f, 213f)
    }
    private val fort = polygon(-11,-9, -5,-11, -5,-5, 5,-5, 5,-11, 11,-9,
        11,7, 0,14, -11,7)
    private var opacity = 255

    private val point = FloatArray(2)
    private val destination = FloatArray(2)
    private val troop = Path()
    private val heroIconRect = android.graphics.RectF()
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val atlasRect = android.graphics.Rect()
    private val heroAtlas by lazy {
        android.graphics.BitmapFactory.decodeResource(resources, R.drawable.match_hero_atlas)
    }
    private val modelData by lazy {
        val json = resources.openRawResource(R.raw.independent_battlefield_model).bufferedReader().use { it.readText() }
        IndependentBattlefield(json)
    }
    private val lanes = arrayOf(
        PathMeasure(Path().apply {
            moveTo(75f, 178f); cubicTo(36f, 124f, 70f, 90f, 117f, 88f)
            cubicTo(158f, 87f, 166f, 79f, 194f, 57f); quadTo(249f, 21f, 330f, 66f)
        }, false),
        PathMeasure(Path().apply {
            moveTo(75f, 178f); cubicTo(122f, 165f, 145f, 143f, 182f, 134f)
            cubicTo(229f, 126f, 261f, 90f, 330f, 66f)
        }, false),
        PathMeasure(Path().apply {
            moveTo(75f, 178f); cubicTo(124f, 224f, 185f, 225f, 231f, 201f)
            cubicTo(290f, 183f, 369f, 150f, 330f, 66f)
        }, false),
    )
    private val clock = android.os.Handler(android.os.Looper.getMainLooper())
    private var match: BattlefieldMatch? = null
    private var running = false
    private var tickAt = 0L
    private var lastSeconds = -1
    private var timer = "00:00"
    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val now = android.os.SystemClock.uptimeMillis()
            match?.step((now - tickAt) / 1000f)
            tickAt = now
            invalidateSelf()
            clock.postDelayed(this, 66L)
        }
    }

    fun playMatch() {
        if (!featured || running) return
        if (match == null) match = BattlefieldMatch(nextDraft = modelData::next, heroStats = modelData.stats)
        running = true
        tickAt = android.os.SystemClock.uptimeMillis()
        clock.post(tick)
    }

    fun pauseMatch() {
        running = false
        clock.removeCallbacks(tick)
    }

    fun hideMatch() {
        pauseMatch()
        match = null
        invalidateSelf()
    }

    private fun drawMatch(c: Canvas, model: BattlefieldMatch, green: Int, amber: Int) {
        for (hit in model.hits) {
            val lane = lanes[hit.lane]
            lane.getPosTan(lane.length * hit.from.coerceIn(0f, 1f), point, null)
            lane.getPosTan(lane.length * hit.to.coerceIn(0f, 1f), destination, null)
            val t = (hit.age / .20f).coerceIn(0f, 1f)
            val x = point[0] + (destination[0] - point[0]) * t
            val y = point[1] + (destination[1] - point[1]) * t
            paint.color = if (hit.side == 0) green else amber
            paint.alpha = (opacity * (1f - hit.age / .36f) * .79f).toInt().coerceIn(0, 255)
            if (hit.emphatic) {
                paint.strokeWidth = 1.1f
                c.drawLine((x + point[0]) * .5f, (y + point[1]) * .5f, x, y, paint)
            }
            c.drawCircle(x, y, if (hit.emphatic) 2.4f else 1.25f, paint)
        }
        for (piece in model.pieces) {
            if (piece.p !in 0.024f..0.976f || piece.kind == BattlefieldMatch.Kind.CORE) continue
            val lane = lanes[piece.lane]
            lane.getPosTan(lane.length * piece.p, point, null)
            val tone = if (piece.side == 0) green else amber
            val x = point[0]
            val y = point[1] + when (piece.kind) {
                BattlefieldMatch.Kind.CREEP -> (piece.variation - .5f) * 7f
                BattlefieldMatch.Kind.HERO -> (piece.pick?.offset ?: 0f) * if (piece.side == 0) 1f else -1f
                else -> 0f
            }
            paint.color = tone
            when (piece.kind) {
                BattlefieldMatch.Kind.CREEP -> {
                    paint.alpha = opacity * 182 / 255
                    c.drawCircle(x, y, 1.85f, paint)
                }
                BattlefieldMatch.Kind.TOWER -> {
                    paint.alpha = opacity * 178 / 255
                    c.drawRoundRect(x-3.8f, y-3.8f, x+3.8f, y+3.8f, 1.3f, 1.3f, paint)
                }
                BattlefieldMatch.Kind.HERO -> {
                    val tile = piece.pick?.let { modelData.atlasIndex[it.id] }
                    val icon = heroAtlas
                    if (tile != null && icon != null) {
                        val left = (tile % 16) * 40
                        val top = (tile / 16) * 40
                        atlasRect.set(left, top, left + 40, top + 40)
                        paint.alpha = opacity
                        c.drawRoundRect(x-7.5f, y-7.5f, x+7.5f, y+7.5f, 3f, 3f, paint)
                        heroIconRect.set(x-6f, y-6f, x+6f, y+6f)
                        iconPaint.alpha = opacity
                        c.drawBitmap(icon, atlasRect, heroIconRect, iconPaint)
                    } else {
                        paint.alpha = opacity
                        troop.reset()
                        troop.moveTo(x, y-5.3f); troop.lineTo(x+4.4f, y)
                        troop.lineTo(x, y+4.8f); troop.lineTo(x-4.4f, y); troop.close()
                        c.drawPath(troop, paint)
                    }
                }
                BattlefieldMatch.Kind.CORE -> Unit
            }
            if (piece.kind != BattlefieldMatch.Kind.CREEP) {
                paint.color = if (light) 0xFFE1DCD3.toInt() else 0xFF1A2228.toInt()
                paint.alpha = opacity * 217 / 255
                c.drawRect(x-5f, y+7f, x+5f, y+8.8f, paint)
                paint.color = tone
                paint.alpha = opacity * 230 / 255
                c.drawRect(x-5f, y+7f, x-5f + 10f * (piece.hp / piece.maxHp).coerceIn(0f, 1f), y+8.8f, paint)
            }
        }
        val gameSeconds = model.gameSeconds
        if (gameSeconds != lastSeconds) {
            timer = "%02d:%02d".format(java.util.Locale.ROOT, gameSeconds / 60, gameSeconds % 60)
            lastSeconds = gameSeconds
        }
        val neutral = if (light) 0xFF343E42.toInt() else 0xFFE0E7EE.toInt()
        paint.color = if (light) 0xFFEDEAE2.toInt() else 0xFF161E26.toInt()
        paint.alpha = opacity * 223 / 255
        c.drawRoundRect(43f, 226f, 357f, 248f, 8f, 8f, paint)
        paint.textSize = 12f
        paint.textAlign = Paint.Align.CENTER
        val winner = model.winner
        if (winner == null) {
            val purchase = model.purchase
            if (purchase != null && model.elapsed - purchase.displayedAt < 2.25f) {
                val name = modelData.names[purchase.hero].orEmpty()
                val itemInfo = if (purchase.exact) "$name · ${purchase.item}" else "$name · ≈ ${purchase.item}"
                paint.textSize = 10.5f
                val pill = (paint.measureText(itemInfo) / 2f + 13f).coerceAtMost(155f)
                paint.color = if (light) 0xFFF0EDE7.toInt() else 0xFF171F26.toInt()
                paint.alpha = opacity * 241 / 255
                c.drawRoundRect(200f-pill, 203f, 200f+pill, 222f, 6f, 6f, paint)
                paint.color = if (purchase.side == 0) green else amber
                c.drawText(itemInfo, 200f, 216f, paint)
                paint.textSize = 12f
            }
            paint.color = neutral
            c.drawText("$simLabel · $timer", 127f, 241f, paint)
            paint.textSize = 10.5f
            c.drawText(killsLabel, 232f, 241f, paint)
            paint.textSize = 12f
            paint.color = green
            c.drawText("R ${model.kills[0]}", 278f, 241f, paint)
            paint.color = neutral
            c.drawText(":", 299f, 241f, paint)
            paint.color = amber
            c.drawText("${model.kills[1]} D", 319f, 241f, paint)
        } else {
            paint.color = if (winner == 0) green else amber
            val team = if (winner == 0) "Radiant" else "Dire"
            val fallen = if (model.destroyedAncient == 0) "Radiant" else "Dire"
            c.drawText("$winLabel $team · $ancientLabel $fallen $destroyedLabel", 200f, 241f, paint)
        }
    }

    private fun drawAncient(c: Canvas, model: BattlefieldMatch?, side: Int,
                           x: Float, y: Float, color: Int) {
        if (model == null) {
            drawFort(c, x, y, color)
            return
        }
        val remaining = model.ancientHealth(side)
        if (remaining > 0f) drawFort(c, x, y, color) else {
            paint.color = if (light) 0xFF786F66.toInt() else 0xFF485259.toInt()
            paint.alpha = opacity * 182 / 255
            c.drawCircle(x, y, 15f, paint)
            paint.color = if (light) 0xFFDCD3C8.toInt() else 0xFFABB2B4.toInt()
            paint.strokeWidth = 2.4f
            c.drawLine(x - 6f, y - 6f, x + 6f, y + 6f, paint)
            c.drawLine(x + 6f, y - 6f, x - 6f, y + 6f, paint)
        }
        paint.color = if (light) 0xFFDED8CF.toInt() else 0xFF121B21.toInt()
        c.drawRoundRect(x-16f, y+18f, x+16f, y+22f, 2f, 2f, paint)
        if (remaining > 0f) {
            paint.color = color
            c.drawRoundRect(x-15f, y+19f, x-15f + 30f*remaining, y+21f, 1f, 1f, paint)
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val top = if (light) 0xFFF6F4EF.toInt() else 0xFF16212B.toInt()
        val base = if (light) 0xFFF0EEE9.toInt() else 0xFF141C24.toInt()
        wash.shader = LinearGradient(0f, 0f, w, h, top, base, Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.clipRect(0f, 0f, w, h)
        wash.alpha = opacity
        canvas.drawRect(0f, 0f, w, h, wash)
        if (featured) {
            val scale = minOf(w * .94f / 400f, h * .29f / 250f)
            canvas.translate((w - 400f * scale) / 2f, h * .985f - 250f * scale)
            canvas.scale(scale, scale)
            coolLight.alpha = opacity
            warmLight.alpha = opacity
            canvas.drawCircle(64f, 179f, 163f, coolLight)
            canvas.drawCircle(329f, 63f, 155f, warmLight)
            layer(canvas, radiant, if (light) 0xFF53766B.toInt() else 0xFF60AA92.toInt(), 42)
            layer(canvas, dire, if (light) 0xFF90614C.toInt() else 0xFFC17A5F.toInt(), 42)
            layer(canvas, forest, if (light) 0xFF6D8574.toInt() else 0xFF11191F.toInt(), 58)
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = 6f
            layer(canvas, shore, if (light) 0xFF719E9D.toInt() else 0xFF9BBBC6.toInt(), 45)
            paint.style = Paint.Style.FILL
            val green = if (light) 0xFF2D6153.toInt() else 0xFF8FD4B5.toInt()
            val amber = if (light) 0xFF874B34.toInt() else 0xFFF5AC85.toInt()
            drawAncient(canvas, match, 0, 75f, 178f, green)
            drawAncient(canvas, match, 1, 330f, 66f, amber)
            match?.let { drawMatch(canvas, it, green, amber) }
        }
        canvas.restore()
    }

    private fun drawFort(c: Canvas, x: Float, y: Float, color: Int) {
        c.save()
        c.translate(x, y)
        paint.color = color
        paint.alpha = opacity * 41 / 255
        c.drawCircle(0f, 0f, 20f, paint)
        layer(c, fort, color, 142)
        c.restore()
    }

    private fun layer(c: Canvas, path: Path, color: Int, alpha: Int) {
        paint.color = color
        paint.alpha = opacity * alpha / 255
        c.drawPath(path, paint)
    }

    private fun polygon(vararg points: Int) = Path().apply {
        moveTo(points[0].toFloat(), points[1].toFloat())
        for (i in 2 until points.size step 2) lineTo(points[i].toFloat(), points[i + 1].toFloat())
        close()
    }

    override fun setAlpha(alpha: Int) { opacity = alpha; invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) {
        wash.colorFilter = filter
        paint.colorFilter = filter
        iconPaint.colorFilter = filter
        coolLight.colorFilter = filter
        warmLight.colorFilter = filter
        invalidateSelf()
    }
    @Deprecated("Drawable opacity is not used by modern rendering.")
    override fun getOpacity(): Int = if (opacity == 255) PixelFormat.OPAQUE else PixelFormat.TRANSLUCENT

    internal companion object {
        private const val KEY = "radar_backdrop_enabled"
        private fun prefs(context: Context) = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)

        fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY, true)
        fun select(context: Context, enabled: Boolean) { prefs(context).edit().putBoolean(KEY, enabled).apply() }

        fun of(context: Context, plain: Int, featured: Boolean = false): Drawable {
            if (!enabled(context)) return ColorDrawable(plain)
            val labels = when (L10n.language(context)) {
                "en" -> listOf("Simulation", "Victory:", "Kills", "Ancient", "destroyed")
                "uk" -> listOf("Симуляція", "Перемога:", "Вбивства", "Трон", "зруйновано")
                else -> listOf("Симуляция", "Победа:", "Убийства", "Трон", "разрушен")
            }
            return RadarBackdrop(Theme.isLight(context), featured, labels[0], labels[1], labels[2],
                labels[3], labels[4], context.resources)
        }
    }
}
