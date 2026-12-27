package com.smartgallery.ui.viewer

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import java.util.concurrent.Executors
import kotlin.math.abs

private val SharedTileDecoderExecutor = Executors.newFixedThreadPool(
    Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
)

internal fun createPagerImageContainer(
    context: Context,
    uri: Uri,
    cacheTag: String,
    onSingleTap: () -> Unit
): PagerTouchBridgeLayout {
    val imageView = PagerFriendlySubsamplingImageView(context).apply {
        orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
        setExecutor(SharedTileDecoderExecutor)
        setEagerLoadingEnabled(true)
        setDoubleTapZoomDuration(220)
        setPanLimit(SubsamplingScaleImageView.PAN_LIMIT_INSIDE)
        setQuickScaleEnabled(true)
        this.onSingleTap = onSingleTap
        setImage(ImageSource.uri(uri))
        tag = cacheTag
    }
    return PagerTouchBridgeLayout(context).apply {
        addView(
            imageView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        allowDisallowIntercept = { imageView.shouldOwnGesture() }
    }
}

internal fun updatePagerImageContainer(
    container: PagerTouchBridgeLayout,
    uri: Uri,
    cacheTag: String,
    onSingleTap: () -> Unit
) {
    val imageView = container.getChildAt(0) as? PagerFriendlySubsamplingImageView ?: return
    imageView.onSingleTap = onSingleTap
    container.allowDisallowIntercept = { imageView.shouldOwnGesture() }
    if (imageView.tag != cacheTag) {
        imageView.orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
        imageView.setImage(ImageSource.uri(uri))
        imageView.tag = cacheTag
    }
}

/**
 * Intercepts SubsamplingScaleImageView's internal `parent.requestDisallowInterceptTouchEvent(true)`
 * calls so Compose's HorizontalPager can smoothly intercept horizontal swipes when the image
 * is zoomed out (or panned to a horizontal edge), while preserving pinch-zoom & double-tap zoom.
 */
internal class PagerTouchBridgeLayout(context: Context) : FrameLayout(context) {
    var allowDisallowIntercept: () -> Boolean = { false }

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept && !allowDisallowIntercept()) {
            super.requestDisallowInterceptTouchEvent(false)
            return
        }
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }
}

/**
 * SubsamplingScaleImageView subclass tuned for smooth Compose HorizontalPager interop.
 */
@SuppressLint("ViewConstructor")
private class PagerFriendlySubsamplingImageView(context: Context) : SubsamplingScaleImageView(context) {
    var onSingleTap: (() -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var isMultiTouch = false
    private var gestureLockedToPager = false
    private var gestureLockedToImage = false

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                onSingleTap?.invoke()
                return true
            }
        }
    )

    override fun onReady() {
        super.onReady()
        applyDynamicZoomLimits()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyDynamicZoomLimits()
    }

    /**
     * Prevents small/low-resolution images from hitting SSIV's DPI-based maxScale or
     * doubleTapZoomScale at fit-to-screen size (which previously disabled zoom completely).
     */
    private fun applyDynamicZoomLimits() {
        if (!isReady || sWidth <= 0 || sHeight <= 0 || width <= 0 || height <= 0) return
        val effW = if (appliedOrientation == 90 || appliedOrientation == 270) sHeight else sWidth
        val effH = if (appliedOrientation == 90 || appliedOrientation == 270) sWidth else sHeight
        val fitScale = minOf(width.toFloat() / effW.toFloat(), height.toFloat() / effH.toFloat())
            .takeIf { it > 0f } ?: minScale.takeIf { it > 0f } ?: 1f

        val densityDpi = resources.displayMetrics.densityDpi.toFloat().coerceAtLeast(160f)
        val dpiMaxScale = densityDpi / 40f
        val dpiDoubleTapScale = densityDpi / 120f

        val targetMaxScale = maxOf(dpiMaxScale, fitScale * 6f)
        val targetDoubleTapScale = maxOf(dpiDoubleTapScale, fitScale * 2.5f)
            .coerceAtMost(targetMaxScale)

        setMaxScale(targetMaxScale)
        setDoubleTapZoomScale(targetDoubleTapScale)
    }

    fun shouldOwnGesture(): Boolean {
        if (isMultiTouch) return true
        if (gestureLockedToPager) return false
        if (gestureLockedToImage) return true
        return isZoomedIn()
    }

    override fun canScrollHorizontally(direction: Int): Boolean {
        if (!isZoomedIn()) return false
        val c = center ?: return false
        val visibleHalfWidthInSource = (width / 2f) / scale
        return if (direction < 0) {
            c.x - visibleHalfWidthInSource > 2f
        } else {
            c.x + visibleHalfWidthInSource < sWidth - 2f
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestureDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                isMultiTouch = false
                gestureLockedToPager = false
                gestureLockedToImage = false
                // Disable single-finger pan when zoomed out so swipes never jitter the image
                isPanEnabled = isZoomedIn()
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                isMultiTouch = true
                gestureLockedToPager = false
                gestureLockedToImage = true
                isPanEnabled = true
                parent?.requestDisallowInterceptTouchEvent(true)
            }

            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2 || isMultiTouch) {
                    isMultiTouch = true
                    isPanEnabled = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                } else {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    val moved = abs(dx) > touchSlop || abs(dy) > touchSlop
                    if (moved && !gestureLockedToPager && !gestureLockedToImage) {
                        val isHorizontal = abs(dx) > abs(dy) * 0.9f
                        if (!isZoomedIn() && isHorizontal) {
                            gestureLockedToPager = true
                        } else if (isZoomedIn() && isHorizontal && isAtHorizontalEdge(dx)) {
                            gestureLockedToPager = true
                        } else {
                            gestureLockedToImage = true
                        }
                    }
                    isPanEnabled = isZoomedIn() && !gestureLockedToPager
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isMultiTouch = false
                gestureLockedToPager = false
                gestureLockedToImage = false
                isPanEnabled = true
            }
        }

        val handled = super.onTouchEvent(event)
        // Re-assert disallowIntercept=false AFTER super.onTouchEvent so SSIV never overrides it
        if (!shouldOwnGesture()) {
            parent?.requestDisallowInterceptTouchEvent(false)
        }
        return handled
    }

    private fun isZoomedIn(): Boolean {
        return isReady && minScale > 0f && scale > minScale * 1.04f
    }

    private fun isAtHorizontalEdge(dragDx: Float): Boolean {
        val c = center ?: return true
        val visibleHalfWidthInSource = (width / 2f) / scale
        return if (dragDx > 0f) {
            c.x - visibleHalfWidthInSource <= 2f
        } else {
            c.x + visibleHalfWidthInSource >= sWidth - 2f
        }
    }
}
