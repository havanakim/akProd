package com.bsd.akProd

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Bundle
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

/**
 * Runs the app's mono OCR (MonoTableOcr) on assets/holding1120 photos and compares with the
 * photo truth in assets/holding1120/truth.json. Never writes to DB.
 */
object MonoWordDump {
    fun run(runner: Instrumentation, assets: Context, target: Context, only: String? = null, skip: Set<String> = emptySet()) {
        val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val korean = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        val report = JSONObject()
        val failures = mutableListOf<String>()
        try {
            val truth = JSONObject(assets.assets.open("holding1120/truth.json").bufferedReader().readText())
            JSONObject(assets.assets.open("metering1120/truth.json").bufferedReader().readText()).let { m -> m.keys().forEach { truth.put(it, m.get(it)) } }
            JSONObject(assets.assets.open("miracon1120/truth.json").bufferedReader().readText()).let { m -> m.keys().forEach { truth.put(it, m.get(it)) } }
            JSONObject(assets.assets.open("pbfive1130/truth.json").bufferedReader().readText()).let { m -> m.keys().forEach { truth.put(it, m.get(it)) } }
            JSONObject(assets.assets.open("pbinjection1127/truth.json").bufferedReader().readText()).let { m -> m.keys().forEach { truth.put(it, m.get(it)) } }
            JSONObject(assets.assets.open("pbmiracon1127/truth.json").bufferedReader().readText()).let { m -> m.keys().forEach { truth.put(it, m.get(it)) } }
            runBlocking {
                val photos = assets.assets.list("holding1120").orEmpty().filter { it.endsWith(".jpg") }.sorted().map { "holding1120/$it" } +
                    assets.assets.list("positions").orEmpty().sorted().map { "positions/$it" } +
                    assets.assets.list("metering1120").orEmpty().filter { it.endsWith(".jpg") }.sorted().map { "metering1120/$it" } +
                    assets.assets.list("miracon1120").orEmpty().filter { it.endsWith(".jpg") }.sorted().map { "miracon1120/$it" } +
                    // PB 6호기 (SPE-150) MIRACON-I 계량·배압 photos, read as the PB 계량/배압 menu reads them.
                    assets.assets.list("pbmiracon1127").orEmpty().filter { it.endsWith(".jpg") }.sorted().map { "pbmiracon1127/$it" } +
                    // PB 6호기 MIRACON-I 사출 및 보압 photos, read as the PB 사출/보압 menu reads them.
                    assets.assets.list("pbinjection1127").orEmpty().filter { it.endsWith(".jpg") }.sorted().map { "pbinjection1127/$it" } +
                    // PBI-IMM-02 HYUNDAI 5-stage 사출 및 보압, read as the PB 사출/보압 menu reads it.
                    assets.assets.list("pbfive1130").orEmpty().filter { it.endsWith(".jpg") }.sorted().map { "pbfive1130/$it" }
                for (path in photos.filter { only == null || it.contains(only) }) {
                    val name = path.substringAfter("/")
                    val page = when {
                        path.startsWith("metering1120") -> Cp14TableReader.METERING
                        path.startsWith("miracon1120") || path.startsWith("pbmiracon1127") -> Cp14TableReader.MIRACON
                        path.startsWith("pbinjection1127") -> Cp14TableReader.MIRACON_INJECTION
                        else -> Cp14TableReader.INJECTION
                    }
                    val decoded = assets.assets.open(path).use { BitmapFactory.decodeStream(it)!! }
                    val rotation = assets.assets.open(path).use { androidx.exifinterface.media.ExifInterface(it).rotationDegrees }
                    val image = if (rotation == 0) decoded else android.graphics.Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height,
                        android.graphics.Matrix().apply { postRotate(rotation.toFloat()) }, true).also { decoded.recycle() }
                    val ocr = MonoTableOcr(image, page, Cp14TableReader.labelsFor(page).keys, skip = skip)
                    ocr.run(latin, korean)
                    val decisions = ocr.decideAll()
                    val values = JSONObject()
                    val expected = truth.optJSONObject(name) ?: truth.getJSONObject(path.substringBefore("/") + "/*")
                    for (key in Cp14TableReader.labelsFor(page).keys) {
                        val decision = decisions[key]
                        val actual = decision?.value
                        values.put(key, JSONObject().put("value", actual ?: JSONObject.NULL)
                            .put("candidates", ocr.candidates[key]?.keys?.joinToString() ?: "")
                            .put("conflict", decision?.conflict?.joinToString() ?: ""))
                        val want = expected.optString(key)
                        if (actual != want) failures.add("$name $key expected=$want actual=$actual candidates=${ocr.candidates[key]?.keys}")
                    }
                    report.put(name, JSONObject().put("headers", ocr.anchors.values.joinToString { "%s@%.4f,%.4f,%.4f,%.4f".format(it.text, it.left, it.top, it.right, it.bottom) })
                        .put("values", values).put("log", ocr.log.toString()))
                    // PB 사출 has two screens: read on the other one, the photo must be recognised as this one.
                    if (path.startsWith("pbinjection1127") || path.startsWith("pbfive1130")) {
                        val other = if (page == Cp14TableReader.INJECTION) Cp14TableReader.MIRACON_INJECTION else Cp14TableReader.INJECTION
                        val probe = MonoTableOcr(image, other, Cp14TableReader.labelsFor(other).keys, skip = skip)
                        probe.run(latin, korean, alive = { !probe.wrongPage })
                        if (!probe.wrongPage || probe.suggestedPage != page)
                            failures.add("$name 화면 자동 인식 실패: $other 에서 wrongPage=${probe.wrongPage} suggested=${probe.suggestedPage}")
                    }
                    image.recycle()
                    File(target.filesDir, "mono-word-dump.json").writeText(report.toString(1))
                    runner.sendStatus(0, Bundle().apply { putString("stream", "$name done\n") })
                }
            }
            val summary = if (failures.isEmpty()) "All fields match photo truth\n" else failures.joinToString("\n", postfix = "\n")
            runner.finish(if (failures.isEmpty()) Activity.RESULT_OK else Activity.RESULT_CANCELED,
                Bundle().apply { putString("stream", summary) })
        } catch (e: Throwable) {
            runner.finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream", e.stackTraceToString()) })
        } finally { latin.close(); korean.close() }
    }
}
