package com.smartgallery.core.ai

import android.os.Debug

/**
 * Returns currently allocated native heap memory in megabytes.
 */
internal fun nativeHeapMb(): Float = Debug.getNativeHeapAllocatedSize() / (1024f * 1024f)
