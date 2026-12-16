package dev.babananick.birch.core.image

import androidx.compose.runtime.Immutable

/**
 * Lightweight immutable descriptor for an Android drawable resource,
 * optionally overriding dark-mode resolution for [ImageSource.PlatformHandle].
 */
@Immutable
public data class AndroidDrawableHandle(
    public val resId: Int,
    public val darkMode: Boolean? = null,
)
