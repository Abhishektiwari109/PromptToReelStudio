package com.prompttoreel.studio.data.provider.visual

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.prompttoreel.studio.domain.model.AspectRatio
import com.prompttoreel.studio.domain.model.ProviderResult
import com.prompttoreel.studio.domain.model.ScenePlan
import com.prompttoreel.studio.domain.provider.VisualProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class LocalMotionGraphicsVisualProvider : VisualProvider {

    override val providerId: String = "local_motion_graphics"
    override val displayName: String = "Local Editorial Motion-Graphics"
    override val requiresApiKey: Boolean = false

    private val palettes = listOf(
        Pair(Color.parseColor("#0B1020"), Color.parseColor("#1B2A4A")),
        Pair(Color.parseColor("#121218"), Color.parseColor("#2A1F3D")),
        Pair(Color.parseColor("#0B191E"), Color.parseColor("#173B47")),
        Pair(Color.parseColor("#191311"), Color.parseColor("#3A241E"))
    )

    private val accents = listOf(
        Color.parseColor("#38BDF8"),
        Color.parseColor("#A78BFA"),
        Color.parseColor("#34D399"),
        Color.parseColor("#FBBF24")
    )

    override suspend fun generateSceneVisual(
        scene: ScenePlan,
        aspectRatio: AspectRatio,
        safeMode: Boolean,
        outputFile: File
    ): ProviderResult<File> = withContext(Dispatchers.Default) {
        val width = aspectRatio.width
        val height = aspectRatio.height
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val paletteIdx = (scene.index - 1).mod(palettes.size)
        val (topColor, bottomColor) = palettes[paletteIdx]
        val accentColor = accents[paletteIdx]

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                topColor, bottomColor, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Subtle editorial grid
        val gridPaint = Paint().apply {
            color = Color.argb(22, 255, 255, 255)
            strokeWidth = 1.5f
        }
        val step = (width / 10f).coerceAtLeast(64f)
        var x = step
        while (x < width) {
            canvas.drawLine(x, 0f, x, height.toFloat(), gridPaint)
            x += step
        }
        var y = step
        while (y < height) {
            canvas.drawLine(0f, y, width.toFloat(), y, gridPaint)
            y += step
        }

        // Ambient glow circle
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(38, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        }
        canvas.drawCircle(width * 0.82f, height * 0.22f, width * 0.28f, glowPaint)

        val margin = width * 0.08f
        val contentWidth = (width - margin * 2).toInt()

        // Scene pill badge
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(45, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        }
        val badgeRect = RectF(margin, height * 0.14f, margin + 230f, height * 0.14f + 54f)
        canvas.drawRoundRect(badgeRect, 27f, 27f, badgePaint)

        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 26f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val badgeLabel = if (safeMode) "SCENE 0${scene.index} • SAFE" else "SCENE 0${scene.index}"
        canvas.drawText(badgeLabel, margin + 24f, height * 0.14f + 36f, badgeTextPaint)

        // Accent bar
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
        }
        canvas.drawRoundRect(
            RectF(margin, height * 0.24f, margin + 92f, height * 0.24f + 8f),
            4f, 4f, barPaint
        )

        // Headline
        val headlinePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = if (aspectRatio == AspectRatio.PORTRAIT_9_16) 56f else 52f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val headlineLayout = StaticLayout.Builder
            .obtain(scene.headline, 0, scene.headline.length, headlinePaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(6f, 1.05f)
            .setMaxLines(3)
            .build()

        canvas.save()
        canvas.translate(margin, height * 0.28f)
        headlineLayout.draw(canvas)
        canvas.restore()

        // Body / VO excerpt
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 226, 232, 240)
            textSize = if (aspectRatio == AspectRatio.PORTRAIT_9_16) 34f else 30f
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        }
        val bodyLayout = StaticLayout.Builder
            .obtain(scene.voLine, 0, scene.voLine.length, bodyPaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(8f, 1.15f)
            .setMaxLines(5)
            .build()

        val bodyTop = height * 0.28f + headlineLayout.height + 36f
        canvas.save()
        canvas.translate(margin, bodyTop)
        bodyLayout.draw(canvas)
        canvas.restore()

        // Footer motion-graphics metadata
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(135, 148, 163, 184)
            textSize = 22f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        canvas.drawText(
            "PROMPTTOREEL EDITORIAL ENGINE • ${scene.kenBurnsPreset.name}",
            margin,
            height * 0.90f,
            footerPaint
        )

        outputFile.parentFile?.mkdirs()
        FileOutputStream(outputFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        bitmap.recycle()

        ProviderResult.Success(outputFile, providerName = displayName)
    }
}
