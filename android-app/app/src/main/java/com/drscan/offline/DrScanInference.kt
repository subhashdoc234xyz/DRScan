package com.drscan.offline

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.json.JSONObject
import java.nio.FloatBuffer
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

data class Prediction(
    val grade: Int,
    val confidence: Float,
    val probabilities: FloatArray,
    val heatmap: Bitmap,
    val quality: String,
    val qualityReason: String,
    val elapsedMs: Long,
)

data class TimingSummary(val averageMs: Double, val medianMs: Double)

class DrScanInference(context: Context) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val weights: Array<FloatArray>
    private val bias: FloatArray
    val modelVersion: String
    val modelSizeBytes: Long
    private val mean = floatArrayOf(.485f, .456f, .406f)

    init {
        val model = context.assets.open("drscan.onnx")
        modelSizeBytes = model.available().toLong()
        val bytes = model.use { it.readBytes() }
        session = env.createSession(bytes)
        val json = JSONObject(context.assets.open("classifier_weights.json").bufferedReader().use { it.readText() })
        val rows = json.getJSONArray("weights")
        weights = Array(rows.length()) { c ->
            val row = rows.getJSONArray(c)
            FloatArray(row.length()) { row.getDouble(it).toFloat() }
        }
        val b = json.getJSONArray("bias")
        bias = FloatArray(b.length()) { b.getDouble(it).toFloat() }
        modelVersion = json.optString("model_version", "DRScan EfficientNet-B0")
    }

    fun predict(source: Bitmap): Prediction {
        val start = System.nanoTime()
        val cropped = cropBlackBorder(source)
        val inputBitmap = Bitmap.createScaledBitmap(cropped, 384, 384, true)
        val input = FloatArray(3 * 384 * 384)
        val pixels = IntArray(384 * 384)
        inputBitmap.getPixels(pixels, 0, 384, 0, 0, 384, 384)
        var i = 0
        for (y in 0 until 384) for (x in 0 until 384) {
            val p = pixels[y * 384 + x]
            input[i] = Color.red(p) / 255f; input[384 * 384 + i] = Color.green(p) / 255f; input[2 * 384 * 384 + i] = Color.blue(p) / 255f
            i++
        }
        val tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, 384, 384))
        val outputs = session.run(mapOf("image" to tensor))
        val logits = (outputs[0].value as Array<FloatArray>)[0]
        val feature = outputs[1].value as Array<Array<Array<FloatArray>>>
        val probabilities = softmax(logits)
        val grade = probabilities.indices.maxBy { probabilities[it] }
        val heat = camOverlay(inputBitmap, feature[0], weights[grade], mean)
        val (q, reason) = quality(inputBitmap)
        outputs.close(); tensor.close(); inputBitmap.recycle(); cropped.recycle()
        return Prediction(grade, probabilities[grade], probabilities, heat, q, reason, (System.nanoTime() - start) / 1_000_000)
    }

    /** Benchmark only ONNX Runtime's session.run call, with input preparation outside the timer. */
    fun benchmarkInference(source: Bitmap, warmups: Int = 10, timedRuns: Int = 100): TimingSummary {
        val tensor = createInputTensor(source)
        val inputs = mapOf("image" to tensor)
        try {
            repeat(warmups) { session.run(inputs).close() }
            val durations = DoubleArray(timedRuns)
            for (index in 0 until timedRuns) {
                val start = System.nanoTime()
                val outputs = session.run(inputs)
                durations[index] = (System.nanoTime() - start) / 1_000_000.0
                outputs.close()
            }
            return summarize(durations)
        } finally {
            tensor.close()
        }
    }

    private fun createInputTensor(source: Bitmap): OnnxTensor {
        val cropped = cropBlackBorder(source)
        val inputBitmap = Bitmap.createScaledBitmap(cropped, 384, 384, true)
        try {
            val input = FloatArray(3 * 384 * 384)
            val pixels = IntArray(384 * 384)
            inputBitmap.getPixels(pixels, 0, 384, 0, 0, 384, 384)
            var i = 0
            for (y in 0 until 384) for (x in 0 until 384) {
                val p = pixels[y * 384 + x]
                input[i] = Color.red(p) / 255f
                input[384 * 384 + i] = Color.green(p) / 255f
                input[2 * 384 * 384 + i] = Color.blue(p) / 255f
                i++
            }
            return OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, 384, 384))
        } finally {
            if (inputBitmap !== cropped && inputBitmap !== source) inputBitmap.recycle()
            if (cropped !== source) cropped.recycle()
        }
    }

    private fun cropBlackBorder(bitmap: Bitmap): Bitmap {
        val w = bitmap.width; val h = bitmap.height
        val step = max(1, min(w, h) / 500)
        val threshold = 18
        var left = w; var right = 0; var top = h; var bottom = 0
        for (y in 0 until h step step) for (x in 0 until w step step) {
            val c = bitmap.getPixel(x, y)
            if (Color.red(c) + Color.green(c) + Color.blue(c) > threshold * 3) {
                left = min(left, x); right = max(right, x); top = min(top, y); bottom = max(bottom, y)
            }
        }
        if (right <= left || bottom <= top) return bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val padX = ((right - left) * .015f).toInt(); val padY = ((bottom - top) * .015f).toInt()
        left = max(0, left - padX); top = max(0, top - padY); right = min(w - 1, right + padX); bottom = min(h - 1, bottom + padY)
        return Bitmap.createBitmap(bitmap, left, top, right - left + 1, bottom - top + 1)
    }

    private fun softmax(logits: FloatArray): FloatArray {
        val m = logits.maxOrNull() ?: 0f
        val e = FloatArray(logits.size) { exp((logits[it] - m).toDouble()).toFloat() }
        val sum = e.sum().coerceAtLeast(1e-12f)
        return FloatArray(e.size) { e[it] / sum }
    }

    private fun quality(bitmap: Bitmap): Pair<String, String> {
        val w = 128; val h = 128
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val p = IntArray(w * h); small.getPixels(p, 0, w, 0, 0, w, h)
        val gray = FloatArray(p.size) { .299f * Color.red(p[it]) + .587f * Color.green(p[it]) + .114f * Color.blue(p[it]) }
        var brightness = 0.0; var lapSq = 0.0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val k = y * w + x; brightness += gray[k]
            val lap = gray[k - 1] + gray[k + 1] + gray[k - w] + gray[k + w] - 4 * gray[k]
            lapSq += lap * lap
        }
        small.recycle()
        val meanB = brightness / ((w - 2) * (h - 2)); val variance = lapSq / ((w - 2) * (h - 2))
        val problems = mutableListOf<String>()
        if (variance < 55) problems += "image may be blurry (sharpness score ${"%.1f".format(variance)}; target ≥ 55)"
        if (meanB < 25) problems += "image may be too dark (mean brightness ${"%.1f".format(meanB)}/255)"
        else if (meanB > 225) problems += "image may be overexposed (mean brightness ${"%.1f".format(meanB)}/255)"
        return if (problems.isEmpty()) "Good" to "sharpness ${"%.1f".format(variance)}, mean brightness ${"%.1f".format(meanB)}/255" else "Poor" to problems.joinToString("; ")
    }

    private fun camOverlay(bitmap: Bitmap, feature: Array<Array<FloatArray>>, classWeights: FloatArray, imageMean: FloatArray): Bitmap {
        val channels = feature.size; val fh = feature[0].size; val fw = feature[0][0].size
        val cam = FloatArray(fh * fw)
        for (c in 0 until min(channels, classWeights.size)) for (y in 0 until fh) for (x in 0 until fw)
            cam[y * fw + x] += classWeights[c] * feature[c][y][x]
        var lo = Float.POSITIVE_INFINITY; var hi = 0f
        for (i in cam.indices) { cam[i] = max(0f, cam[i]); lo = min(lo, cam[i]); hi = max(hi, cam[i]) }
        val range = (hi - lo).coerceAtLeast(1e-8f)
        val w = bitmap.width; val h = bitmap.height
        val src = IntArray(w * h); bitmap.getPixels(src, 0, w, 0, 0, w, h)
        val dst = IntArray(src.size)
        for (y in 0 until h) for (x in 0 until w) {
            val fx = x.toFloat() * (fw - 1) / max(1, w - 1); val fy = y.toFloat() * (fh - 1) / max(1, h - 1)
            val x0 = fx.toInt(); val y0 = fy.toInt(); val x1 = min(fw - 1, x0 + 1); val y1 = min(fh - 1, y0 + 1)
            val a = fx - x0; val b = fy - y0
            val v = (((cam[y0 * fw + x0] * (1 - a) + cam[y0 * fw + x1] * a) * (1 - b)) + ((cam[y1 * fw + x0] * (1 - a) + cam[y1 * fw + x1] * a) * b) - lo) / range
            val heat = jet(v.coerceIn(0f, 1f)); val base = src[y * w + x]; val alpha = .42f * v.coerceIn(0f, 1f)
            dst[y * w + x] = Color.rgb((Color.red(base) * (1 - alpha) + heat[0] * alpha).toInt(), (Color.green(base) * (1 - alpha) + heat[1] * alpha).toInt(), (Color.blue(base) * (1 - alpha) + heat[2] * alpha).toInt())
        }
        return Bitmap.createBitmap(dst, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun jet(v: Float): IntArray {
        fun ch(x: Float) = (255 * (1.5f - kotlin.math.abs(4 * x - 3)).coerceIn(0f, 1f)).toInt()
        fun mid(x: Float) = (255 * (1.5f - kotlin.math.abs(4 * x - 2)).coerceIn(0f, 1f)).toInt()
        fun low(x: Float) = (255 * (1.5f - kotlin.math.abs(4 * x - 1)).coerceIn(0f, 1f)).toInt()
        return intArrayOf(ch(v), mid(v), low(v))
    }

    override fun close() { session.close() }
}

private fun summarize(values: DoubleArray): TimingSummary {
    require(values.isNotEmpty())
    val sorted = values.sortedArray()
    val median = if (sorted.size % 2 == 0) {
        (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
    } else sorted[sorted.size / 2]
    return TimingSummary(values.average(), median)
}
