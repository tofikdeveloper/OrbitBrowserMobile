package com.orbitbrowser.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.min

/**
 * Holds the page. A swipe that starts at the left edge goes back, at the right
 * edge forward; a round arrow follows the finger. Taps and ordinary scrolling
 * pass straight to the page. (With Android's gesture navigation the system's
 * own back swipe takes the edges first, which does the same.)
 */
@SuppressLint("ViewConstructor")
class EdgeFrame(context: Context) : FrameLayout(context) {
    var onBack: () -> Unit = {}
    var onForward: () -> Unit = {}
    var canBack: () -> Boolean = { false }
    var canForward: () -> Boolean = { false }
    var accent: Int = 0xFF4778CF.toInt()
    var surface: Int = 0xFFFFFFFF.toInt()

    private val density = resources.displayMetrics.density
    private val edge = 22 * density
    private val goal = 96 * density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var startX = 0f
    private var startY = 0f
    private var side = 0
    private var dragging = false
    private var pull = 0f
    private var pointerY = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    init {
        setWillNotDraw(false)
    }

    // dispatch, not intercept: the WebView asks its parents not to intercept
    // as soon as a finger moves, so the edge swipe is decided here first
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = e.x
                startY = e.y
                dragging = false
                pull = 0f
                side = when {
                    e.x < edge && canBack() -> -1
                    e.x > width - edge && canForward() -> 1
                    else -> 0
                }
            }
            MotionEvent.ACTION_MOVE -> if (side != 0 && !dragging) {
                val dx = e.x - startX
                val dy = e.y - startY
                if (abs(dx) > slop && abs(dx) > abs(dy) * 1.6f && (dx > 0) == (side < 0)) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    val cancel = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                }
            }
        }
        if (!dragging) return super.dispatchTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                pull = min(1.25f, abs(e.x - startX) / goal)
                pointerY = e.y
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val done = pull >= 1f
                val back = side < 0
                reset()
                if (done) if (back) onBack() else onForward()
            }
            MotionEvent.ACTION_CANCEL -> reset()
        }
        return true
    }

    private fun reset() {
        dragging = false
        pull = 0f
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!dragging || pull <= 0f) return
        val r = 22 * density
        val travel = min(pull, 1f) * (r * 2.2f)
        val cx = if (side < 0) -r + travel else width + r - travel
        val cy = pointerY.coerceIn(r * 2, height - r * 2)
        val ready = pull >= 1f
        paint.style = Paint.Style.FILL
        paint.color = if (ready) accent else surface
        paint.setShadowLayer(6 * density, 0f, 2 * density, 0x40000000)
        canvas.drawCircle(cx, cy, r, paint)
        paint.clearShadowLayer()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.6f * density
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = if (ready) surface else accent
        val a = 6 * density
        path.reset()
        if (side < 0) {
            path.moveTo(cx + a * 0.5f, cy - a); path.lineTo(cx - a * 0.5f, cy); path.lineTo(cx + a * 0.5f, cy + a)
        } else {
            path.moveTo(cx - a * 0.5f, cy - a); path.lineTo(cx + a * 0.5f, cy); path.lineTo(cx - a * 0.5f, cy + a)
        }
        canvas.drawPath(path, paint)
    }
}
