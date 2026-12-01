package com.codex.appgoodwords.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 책 사진의 글자를 휴대폰 안에서 읽습니다(ML Kit 한국어 — 사용자가 정함, 2026-12-01). 모델은 Play 서비스가 한 번 받아 두고
 * (manifest `ocr_korean`), 그 뒤로는 인터넷 없이 읽습니다. 아직 받는 중이면 잠깐 기다렸다 다시 해 봅니다.
 * 사진은 어디에도 보내거나 남기지 않습니다. 단어마다 그 자리의 색을 보고 형광펜 친 것인지 적습니다([HighlightColors]).
 */
object PhotoTextReader {
    /** 긴 변을 이만큼으로 줄여 읽습니다. 책 한 쪽 글자에 넉넉하고, 큰 사진도 메모리에 무리가 없습니다. */
    private const val MAX_SIDE = 2400

    suspend fun read(context: Context, uri: Uri): List<PhotoQuotes.Word> {
        attach(context)
        val bitmap = withContext(Dispatchers.IO) { load(context, uri) } ?: error("사진을 열 수 없습니다.")
        return try {
            read(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun read(bitmap: Bitmap): List<PhotoQuotes.Word> {
        // 모델을 아직 받지 못했으면 UNAVAILABLE로 실패합니다. 처음 실패하면 Play 서비스에 받아 달라고 하고,
        // 2초씩 띄워 60초까지 기다립니다.
        repeat(30) { attempt ->
            try {
                return readOnce(bitmap)
            } catch (e: MlKitException) {
                if (e.errorCode != MlKitException.UNAVAILABLE) throw e
                if (attempt == 0) requestModel()
                delay(2_000)
            }
        }
        throw IllegalStateException("글자 읽기 모델을 아직 받는 중입니다. 인터넷에 이어진 채로 잠시 뒤 다시 해 보세요.")
    }

    /** 모델 받기를 청합니다. 받는 것은 Play 서비스가 뒤에서 합니다. 실패해도 기다리기는 이어 갑니다. */
    private fun requestModel() {
        val context = appContext ?: return
        val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        runCatching {
            ModuleInstall.getClient(context)
                .installModules(ModuleInstallRequest.newBuilder().addApi(recognizer).build())
                .addOnCompleteListener { recognizer.close() }
        }.onFailure { recognizer.close() }
    }

    @Volatile private var appContext: Context? = null

    /** 모델 받기를 청할 때 쓸 앱 문맥. 사진을 읽기 전에 한 번 넣습니다. */
    fun attach(context: Context) {
        appContext = context.applicationContext
    }

    private suspend fun readOnce(bitmap: Bitmap): List<PhotoQuotes.Word> {
        val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        try {
            val text = suspendCancellableCoroutine { cont ->
                recognizer.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
            return withContext(Dispatchers.Default) {
                val words = mutableListOf<PhotoQuotes.Word>()
                text.textBlocks.forEach { block ->
                    block.lines.forEachIndexed { lineIndex, line ->
                        line.elements.forEachIndexed { i, element ->
                            val lastInLine = i == line.elements.lastIndex
                            words += PhotoQuotes.Word(
                                text = element.text,
                                highlighted = element.boundingBox?.let { highlighted(bitmap, it) } ?: false,
                                lineEnd = lastInLine,
                                blockEnd = lastInLine && lineIndex == block.lines.lastIndex
                            )
                        }
                    }
                }
                words
            }
        } finally {
            recognizer.close()
        }
    }

    /** 단어 상자 안의 점을 성글게 훑습니다(가로세로 최대 24점씩). */
    private fun highlighted(bitmap: Bitmap, box: Rect): Boolean {
        val r = Rect(box)
        if (!r.intersect(0, 0, bitmap.width, bitmap.height) || r.width() < 2 || r.height() < 2) return false
        val stepX = maxOf(1, r.width() / 24)
        val stepY = maxOf(1, r.height() / 24)
        val samples = ArrayList<Int>()
        var y = r.top
        while (y < r.bottom) {
            var x = r.left
            while (x < r.right) {
                samples += bitmap.getPixel(x, y)
                x += stepX
            }
            y += stepY
        }
        return HighlightColors.isHighlighted(samples.toIntArray())
    }

    private fun load(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // 크기만 읽을 때 decodeStream은 언제나 null을 돌려줍니다. 크기가 채워졌는지로 봅니다.
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: Unit
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        // 사진기 사진은 돌린 각도를 EXIF에만 적어 둡니다. 돌려 놓지 않으면 글자를 옆으로 읽습니다.
        val degrees = runCatching {
            resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees() } ?: 0
        }.getOrDefault(0)
        if (degrees == 0) return decoded
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    private fun ExifInterface.rotationDegrees(): Int = when (getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
}
