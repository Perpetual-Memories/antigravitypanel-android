package com.nzd.antigravitypanel.data.cloud

import java.security.SecureRandom

actual fun newCloudDeviceId(): String {
    val bytes = ByteArray(16)
    SecureRandom().nextBytes(bytes)
    val hex = "0123456789abcdef"
    return buildString(32) {
        for (byte in bytes) {
            val value = byte.toInt() and 0xFF
            append(hex[value ushr 4])
            append(hex[value and 0x0F])
        }
    }
}
