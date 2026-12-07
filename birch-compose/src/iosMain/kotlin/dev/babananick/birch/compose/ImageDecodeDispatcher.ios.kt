package dev.babananick.birch.compose

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

internal actual val imageDecodeDispatcher: CoroutineDispatcher = Dispatchers.Default
