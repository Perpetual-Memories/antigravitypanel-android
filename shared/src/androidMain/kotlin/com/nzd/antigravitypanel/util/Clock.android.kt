package com.nzd.antigravitypanel.util

actual fun currentEpochSeconds(): Long = System.currentTimeMillis() / 1000L

actual fun currentEpochMillis(): Long = System.currentTimeMillis()
