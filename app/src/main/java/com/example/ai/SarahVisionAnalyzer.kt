package com.example.ai

import android.graphics.Bitmap
import android.graphics.Color
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

data class VisualColorCluster(
    val name: String,
    val hex: String,
    val ratio: Float
)

data class VisionAnalysisResult(
    val width: Int,
    val height: Int,
    val aspectLabel: String,
    val meanLuminance: Float,
    val rmsContrast: Float,
    val edgeDensity: Float,
    val warmthRatio: Float,
    val dominantColors: List<VisualColorCluster>,
    val sceneClassification: String,
    val summaryNarrative: String
)

object SarahVisionAnalyzer {

    fun analyzeBitmap(bitmap: Bitmap): VisionAnalysisResult {
        val targetW = 144
        val targetH = (bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1) * targetW)
            .toInt().coerceIn(64, 180)
        val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)

        val pixels = IntArray(targetW * targetH)
        scaled.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)

        val lum = FloatArray(pixels.size)
        val colorBuckets = mutableMapOf<Int, Int>()
        var lumSum = 0.0
        var warmPixels = 0

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            lum[i] = y
            lumSum += y
            if (r > b + 15) warmPixels++

            // Quantize to 4-bit per channel for clean palette clustering
            val qr = (r shr 4) shl 4
            val qg = (g shr 4) shl 4
            val qb = (b shr 4) shl 4
            val key = (qr shl 16) or (qg shl 8) or qb
            colorBuckets[key] = (colorBuckets[key] ?: 0) + 1
        }

        val meanLum = (lumSum / pixels.size.coerceAtLeast(1)).toFloat()
        var varSum = 0.0
        for (y in lum) {
            val d = y - meanLum
            varSum += d * d
        }
        val rmsContrast = sqrt(varSum / pixels.size.coerceAtLeast(1)).toFloat()

        // 3x3 Sobel edge density
        var edgeHits = 0
        var edgeCount = 0
        for (y in 1 until targetH - 1) {
            for (x in 1 until targetW - 1) {
                val p00 = lum[(y - 1) * targetW + (x - 1)]
                val p01 = lum[(y - 1) * targetW + x]
                val p02 = lum[(y - 1) * targetW + (x + 1)]
                val p10 = lum[y * targetW + (x - 1)]
                val p12 = lum[y * targetW + (x + 1)]
                val p20 = lum[(y + 1) * targetW + (x - 1)]
                val p21 = lum[(y + 1) * targetW + x]
                val p22 = lum[(y + 1) * targetW + (x + 1)]
                val gx = -p00 + p02 - 2f * p10 + 2f * p12 - p20 + p22
                val gy = -p00 - 2f * p01 - p02 + p20 + 2f * p21 + p22
                val mag = abs(gx) + abs(gy)
                if (mag > 140f) edgeHits++
                edgeCount++
            }
        }
        val edgeDensity = edgeHits.toFloat() / edgeCount.coerceAtLeast(1)
        val warmthRatio = warmPixels.toFloat() / pixels.size.coerceAtLeast(1)

        val dominantColors = colorBuckets.entries
            .sortedByDescending { it.value }
            .take(4)
            .map { (rgb, count) ->
                val r = (rgb shr 16) and 0xFF
                val g = (rgb shr 8) and 0xFF
                val b = rgb and 0xFF
                val hex = String.format(Locale.US, "#%02X%02X%02X", r, g, b)
                VisualColorCluster(
                    name = describeColor(r, g, b),
                    hex = hex,
                    ratio = count.toFloat() / pixels.size.coerceAtLeast(1)
                )
            }

        val sceneClass = when {
            edgeDensity > 0.24f && meanLum < 90f -> "Dark UI / Code Terminal or Technical Telemetry"
            edgeDensity > 0.24f && meanLum >= 90f -> "Document, Schematic, or Structured Text Layout"
            rmsContrast < 32f && meanLum < 55f -> "Low-Light / Night Ambient Frame"
            warmthRatio > 0.52f -> "Warm-Toned Scene or Portrait"
            else -> "Balanced Natural / Object Composition"
        }

        val aspectLabel = when {
            bitmap.width > bitmap.height * 1.15f -> "Landscape (${bitmap.width}x${bitmap.height})"
            bitmap.height > bitmap.width * 1.15f -> "Portrait (${bitmap.width}x${bitmap.height})"
            else -> "Square (${bitmap.width}x${bitmap.height})"
        }

        val paletteLine = dominantColors.joinToString(", ") {
            "${it.name} ${it.hex} (${(it.ratio * 100).toInt()}%)"
        }

        val narrative = buildString {
            append("On-device visual telemetry complete! Here is what my pixel & edge pipeline sees:\n")
            append("• **Scene Profile**: $sceneClass\n")
            append("• **Frame Geometry**: $aspectLabel\n")
            append("• **Lighting & Detail**: Luminance ${meanLum.toInt()}/255, Contrast ${rmsContrast.toInt()}, Sobel Edge Density ${(edgeDensity * 100).toInt()}%\n")
            append("• **Dominant Palette**: $paletteLine")
        }

        if (scaled != bitmap) scaled.recycle()

        return VisionAnalysisResult(
            width = bitmap.width,
            height = bitmap.height,
            aspectLabel = aspectLabel,
            meanLuminance = meanLum,
            rmsContrast = rmsContrast,
            edgeDensity = edgeDensity,
            warmthRatio = warmthRatio,
            dominantColors = dominantColors,
            sceneClassification = sceneClass,
            summaryNarrative = narrative
        )
    }

    private fun describeColor(r: Int, g: Int, b: Int): String {
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        if (maxC < 42) return "Obsidian"
        if (minC > 210) return "Crisp White"
        if (maxC - minC < 24) return if (maxC > 128) "Cool Silver" else "Charcoal Slate"
        return when {
            r >= g && r >= b && g > 110 -> "Warm Amber"
            r >= g && r >= b -> "Coral Crimson"
            g >= r && g >= b && b > 140 -> "Electric Cyan"
            g >= r && g >= b -> "Emerald"
            b >= r && b >= g && r > 120 -> "Violet"
            else -> "Cobalt Blue"
        }
    }
}
