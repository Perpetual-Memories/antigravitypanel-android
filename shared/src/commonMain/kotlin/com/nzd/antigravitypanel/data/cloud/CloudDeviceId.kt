package com.nzd.antigravitypanel.data.cloud

/** 生成一个 32 位小写十六进制的随机设备 ID（Android 侧用 `SecureRandom`）。 */
expect fun newCloudDeviceId(): String
