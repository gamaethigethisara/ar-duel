package com.thisara.arduel

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import java.io.Closeable

/**
 * Looks for a person in each camera frame. It switches between the whole picture (near)
 * and the middle of it enlarged (far), and stays with the view that finds someone.
 */
class Tracker(private val onSeen: (Body?) -> Unit) : ImageAnalysis.Analyzer, Closeable {
    private val zooms = floatArrayOf(1f, 2.4f)
    private val eyes = zooms.map { PoseDetection.getClient(PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.STREAM_MODE).build()) }
    private var view = 0

    override fun analyze(image: ImageProxy) {
        val at = SystemClock.elapsedRealtime() - 30
        val rotation = image.imageInfo.rotationDegrees
        val bmp = try { image.toBitmap() } catch (_: Exception) { null } finally { image.close() }
        if (bmp != null) onSeen(look(bmp, rotation, at))
    }

    fun look(bmp: Bitmap, rotation: Int, at: Long): Body? {
        val zoom = zooms[view]
        val cw = (bmp.width / zoom).toInt(); val ch = (bmp.height / zoom).toInt()
        val part = if (zoom == 1f) bmp else Bitmap.createBitmap(bmp, (bmp.width - cw) / 2, (bmp.height - ch) / 2, cw, ch)
        val side = rotation % 180 != 0
        val w = (if (side) ch else cw).toFloat(); val h = (if (side) cw else ch).toFloat()
        val pose = try { Tasks.await(eyes[view].process(InputImage.fromBitmap(part, rotation))) } catch (_: Exception) { null }
        val marks = pose?.allPoseLandmarks
        var body: Body? = null
        if (marks != null && marks.size == 33) {
            val x = FloatArray(33); val y = FloatArray(33); val s = FloatArray(33)
            for (m in marks) {
                x[m.landmarkType] = (m.position.x - w / 2) / h / zoom
                y[m.landmarkType] = (m.position.y - h / 2) / h / zoom
                s[m.landmarkType] = m.inFrameLikelihood
            }
            body = Body(x, y, s, at, w / h).takeIf { it.real }
        }
        if (body == null) view = (view + 1) % zooms.size
        return body
    }

    override fun close() = eyes.forEach { it.close() }
}
