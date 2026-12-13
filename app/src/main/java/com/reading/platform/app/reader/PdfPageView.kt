package com.reading.platform.app.reader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 单页 PDF 视图：把 PdfRenderer 的一页画成位图，支持双指缩放、拖动、点击左右翻页。
 *
 * 不引第三方 PDF 库的原因：系统自带的 PdfRenderer 足够覆盖「能看、能缩放、能翻页」，
 * 而第三方库会把安装包从 5.8MB 抬到十几 MB，对一个阅读 App 不值当。
 */
class PdfPageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface Listener {
        fun onTapPrev()
        fun onTapNext()
        fun onTapCenter()
        fun onZoomChanged(scale: Float)
    }

    var listener: Listener? = null

    private var renderer: PdfRenderer? = null
    private var page: PdfRenderer.Page? = null
    private var bitmap: Bitmap? = null
    private val matrixValues = FloatArray(9)
    private val matrix = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val dimPaint = Paint().apply { color = 0x66000000 }
    private var baseScale = 1f
    private var userScale = 1f
    private var tx = 0f
    private var ty = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false
    var dimmed: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val next = (userScale * detector.scaleFactor).coerceIn(1f, 5f)
            val factor = next / userScale
            userScale = next
            // 以手指中心为锚点缩放
            tx = detector.focusX - (detector.focusX - tx) * factor
            ty = detector.focusY - (detector.focusY - ty) * factor
            clampTranslate()
            invalidate()
            listener?.onZoomChanged(userScale)
            return true
        }
    })

    private val tapDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val third = width / 3f
            when {
                e.x < third -> listener?.onTapPrev()
                e.x > third * 2 -> listener?.onTapNext()
                else -> listener?.onTapCenter()
            }
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            userScale = if (userScale > 1.05f) 1f else 2.2f
            tx = 0f
            ty = 0f
            clampTranslate()
            invalidate()
            listener?.onZoomChanged(userScale)
            return true
        }
    })

    fun bind(renderer: PdfRenderer?, index: Int, nightDim: Boolean) {
        page?.close()
        page = null
        bitmap?.recycle()
        bitmap = null
        this.renderer = renderer
        dimmed = nightDim
        if (renderer == null || index < 0 || index >= renderer.pageCount) {
            invalidate()
            return
        }
        val p = renderer.openPage(index)
        page = p
        // 2 倍分辨率渲染，缩小显示时字迹才不糊；上限 2400px 避免低端机 OOM
        val targetW = min(2400, max(width, 1080) * 2)
        val ratio = targetW.toFloat() / p.width
        val w = max(1, targetW)
        val h = max(1, (p.height * ratio).toInt())
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bitmap = bmp
        userScale = 1f
        tx = 0f
        ty = 0f
        updateBaseScale()
        invalidate()
    }

    private fun updateBaseScale() {
        val bmp = bitmap ?: return
        if (width == 0 || height == 0) return
        baseScale = min(width.toFloat() / bmp.width, height.toFloat() / bmp.height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateBaseScale()
        clampTranslate()
    }

    private fun clampTranslate() {
        val bmp = bitmap ?: return
        val scale = baseScale * userScale
        val drawW = bmp.width * scale
        val drawH = bmp.height * scale
        val maxTx = max(0f, (drawW - width) / 2f)
        val maxTy = max(0f, (drawH - height) / 2f)
        tx = tx.coerceIn(-maxTx, maxTx)
        ty = ty.coerceIn(-maxTy, maxTy)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(if (dimmed) 0xFF121212.toInt() else 0xFFEFEFEF.toInt())
        val bmp = bitmap ?: return
        matrix.reset()
        val scale = baseScale * userScale
        matrix.postScale(scale, scale)
        matrix.postTranslate((width - bmp.width * scale) / 2f + tx, (height - bmp.height * scale) / 2f + ty)
        canvas.drawBitmap(bmp, matrix, paint)
        if (dimmed) {
            // 夜间只降亮度，不反色：PDF 里的图表反色会失真
            canvas.drawRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), dimPaint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        tapDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress && userScale > 1.01f) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    if (abs(dx) > 2 || abs(dy) > 2) dragging = true
                    tx += dx
                    ty += dy
                    clampTranslate()
                    invalidate()
                }
                lastX = event.x
                lastY = event.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    fun currentScale(): Float = userScale

    fun release() {
        page?.close()
        page = null
        bitmap?.recycle()
        bitmap = null
    }
}