package com.uniflow.uniflow.benchmark

internal actual fun processorCount(): Int = platform.Foundation.NSProcessInfo.processInfo.activeProcessorCount.toInt()
