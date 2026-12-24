package com.nzd.antigravitypanel.data.yyb

import android.util.Base64
import com.nzd.antigravitypanel.data.store.StoreKey
import com.nzd.antigravitypanel.data.store.createKeyValueStore
import com.nzd.antigravitypanel.yyb.mobile.Client
import com.nzd.antigravitypanel.yyb.mobile.Mobile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

private class GoYybLoginEngine(private val client: Client) : YybLoginEngine {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun createQr(): YybQrSession = withContext(Dispatchers.IO) {
        val root = json.parseToJsonElement(client.createQR())
        val obj = root as kotlinx.serialization.json.JsonObject
        YybQrSession(
            id = obj.getValue("session_id").jsonPrimitive.content,
            imageBytes = Base64.decode(
                obj.getValue("image_base64").jsonPrimitive.content,
                Base64.DEFAULT,
            ),
        )
    }

    override suspend fun poll(sessionId: String): YybPollResult = withContext(Dispatchers.IO) {
        val root = json.parseToJsonElement(client.poll(sessionId)) as kotlinx.serialization.json.JsonObject
        YybPollResult(
            status = root.getValue("status").jsonPrimitive.content,
            errCode = root["errcode"]?.jsonPrimitive?.intOrNull,
        )
    }

    override suspend fun confirmAndGetCode(sessionId: String, appId: String): String =
        withContext(Dispatchers.IO) { client.confirmAndGetCode(sessionId, appId) }

    override fun cancel(sessionId: String) {
        client.cancel(sessionId)
    }

    override fun close() {
        client.close()
    }
}

/**
 * 每次进入扫码页新建一个内存协议运行时，但设备身份必须跨会话稳定：
 * 先在加密存储里取 GUID / QIMEI36，没有才让 Go 侧按 PC 2.0.3 的公式生成一对并写回。
 * 这样重启 App 或重新取码不会变成"新设备"，也不会复用已被风控拉黑的旧共享默认值。
 */
actual suspend fun createYybLoginEngine(): YybLoginEngine {
    val store = createKeyValueStore()
    val savedGuid = store.read(StoreKey.YYB_DEVICE_GUID).orEmpty()
    val savedQimei = store.read(StoreKey.YYB_DEVICE_QIMEI36).orEmpty()
    val client = Mobile.newClientWithDevice(savedGuid, savedQimei)
    val guid = client.deviceGUID()
    val qimei = client.deviceQimei36()
    if (guid != savedGuid || qimei != savedQimei) {
        store.write(StoreKey.YYB_DEVICE_GUID, guid)
        store.write(StoreKey.YYB_DEVICE_QIMEI36, qimei)
    }
    return GoYybLoginEngine(client)
}
