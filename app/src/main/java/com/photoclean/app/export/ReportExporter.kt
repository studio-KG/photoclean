package com.photoclean.app.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.photoclean.app.model.AnalysisResult
import com.photoclean.app.model.CleanCategory
import com.photoclean.app.model.MediaCandidate
import com.photoclean.app.util.Formatters
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pro 기능: 정리 결과를 PDF 영수증으로 내보낸다. (네트워크 전송 없음 — 기기 다운로드 폴더에 저장)
 *
 *  - Android 10+ : MediaStore.Downloads/PhotoClean/ 에 저장 (별도 저장 권한 불필요)
 *  - Android 9 이하 : 앱 전용 Documents 폴더에 저장
 */
object ReportExporter {

    data class ExportResult(
        val success: Boolean,
        val location: String?,
        val message: String
    )

    fun exportPdf(
        context: Context,
        result: AnalysisResult,
        trashed: List<MediaCandidate>,
        remainingCount: Int,
        emptied: Boolean
    ): ExportResult {
        return try {
            val pdf = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = pdf.startPage(pageInfo)
            drawReceipt(page.canvas, result, trashed, remainingCount, emptied)
            pdf.finishPage(page)

            val fileName = "photoclean_report_" +
                SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) + ".pdf"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PhotoClean")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri == null) {
                    pdf.close()
                    return ExportResult(false, null, "다운로드 폴더에 파일을 만들지 못했어요.")
                }
                val out = resolver.openOutputStream(uri)
                if (out == null) {
                    pdf.close()
                    return ExportResult(false, null, "리포트를 저장하지 못했어요.")
                }
                out.use { pdf.writeTo(it) }
                pdf.close()
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                ExportResult(
                    true,
                    "Download/PhotoClean/$fileName",
                    "정리 리포트를 저장했어요 · Download/PhotoClean/$fileName"
                )
            } else {
                val dir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir,
                    "PhotoClean"
                )
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, fileName)
                FileOutputStream(file).use { out -> pdf.writeTo(out) }
                pdf.close()
                ExportResult(true, file.absolutePath, "정리 리포트를 저장했어요 · ${file.absolutePath}")
            }
        } catch (e: Exception) {
            ExportResult(false, null, "리포트를 만들지 못했어요: ${e.message ?: "알 수 없는 오류"}")
        }
    }

    private fun drawReceipt(
        canvas: Canvas,
        result: AnalysisResult,
        trashed: List<MediaCandidate>,
        remainingCount: Int,
        emptied: Boolean
    ) {
        val bg = Paint().apply { color = Color.parseColor("#FFFDF8") }
        canvas.drawRect(0f, 0f, 595f, 842f, bg)

        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#191C1F") }
        val ink2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#5F676F") }
        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0B7F63") }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DDD6C7") }

        var y = 70f
        ink2.textSize = 13f
        canvas.drawText("PHOTOCLEAN RECEIPT", 48f, y, ink2)
        y += 34f
        ink.textSize = 30f
        ink.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText("정리 영수증", 48f, y, ink)
        y += 24f
        ink2.textSize = 13f
        ink2.typeface = Typeface.DEFAULT
        canvas.drawText(Formatters.stamp(System.currentTimeMillis()), 48f, y, ink2)

        y += 30f
        canvas.drawLine(48f, y, 547f, y, line)
        y += 36f

        val byCategory = trashed.groupBy { it.category }
        for (cat in CleanCategory.displayOrder) {
            val list = byCategory[cat] ?: continue
            ink.textSize = 17f
            ink.typeface = Typeface.DEFAULT
            canvas.drawText("${cat.label}  ${list.size}개", 48f, y, ink)
            val sizeText = Formatters.bytes(list.sumOf { it.item.sizeBytes })
            canvas.drawText(sizeText, 547f - ink.measureText(sizeText), y, ink)
            y += 30f
        }
        if (byCategory.isEmpty()) {
            ink.textSize = 17f
            canvas.drawText("담은 사진 없음", 48f, y, ink)
            y += 30f
        }

        y += 10f
        canvas.drawLine(48f, y, 547f, y, line)
        y += 48f

        val freed = trashed.sumOf { it.item.sizeBytes }
        val total = result.totalBytes

        ink2.textSize = 13f
        canvas.drawText("휴지통으로 보낸 용량", 48f, y - 24f, ink2)
        accent.textSize = 32f
        accent.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText(Formatters.bytes(freed), 48f, y + 10f, accent)

        ink2.textSize = 13f
        canvas.drawText("남은 사진", 380f, y - 24f, ink2)
        ink.textSize = 24f
        ink.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText("${remainingCount}장", 380f, y + 8f, ink)

        y += 62f
        ink2.textSize = 14f
        canvas.drawText("정리 전  ${Formatters.bytes(total)}", 48f, y - 8f, ink2)
        drawBar(canvas, 48f, y, 499f, 14f, 1f, accent)
        y += 48f
        val after = (total - freed).coerceAtLeast(0L)
        val afterRatio = if (total > 0L) after.toFloat() / total else 0f
        canvas.drawText("정리 후  ${Formatters.bytes(after)}", 48f, y - 8f, ink2)
        drawBar(canvas, 48f, y, 499f, 14f, afterRatio, accent)

        y += 56f
        accent.textSize = 13f
        val stamp = if (emptied) {
            "✓ 영구 삭제 완료 · 공간 반영까지 최대 48~72시간 걸릴 수 있어요"
        } else {
            "✓ 휴지통 보관 30일 · 비우기를 눌러야 공간이 실제로 늘어나요"
        }
        canvas.drawText(stamp, 48f, y, accent)

        y += 30f
        ink2.textSize = 12f
        canvas.drawText("계산은 파일의 실제 크기 합계예요. 추정치로 부풀리지 않았어요.", 48f, y, ink2)
        y += 18f
        canvas.drawText("포토클린은 광고·추적 SDK 0, 서버 전송 0, 인터넷 권한 없이 동작합니다.", 48f, y, ink2)
        y += 18f
        canvas.drawText("정식 버전 9,900원 1회 결제 · 구독 없음", 48f, y, ink2)
    }

    private fun drawBar(
        canvas: Canvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        ratio: Float,
        paint: Paint
    ) {
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E9E3D7") }
        canvas.drawRoundRect(RectF(x, y, x + w, y + h), h / 2f, h / 2f, track)
        if (ratio > 0f) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = paint.color }
            canvas.drawRoundRect(
                RectF(x, y, x + w * ratio.coerceIn(0f, 1f), y + h),
                h / 2f, h / 2f, fill
            )
        }
    }
}
