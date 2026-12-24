package com.nzd.antigravitypanel.data.cloud

import com.nzd.antigravitypanel.data.backup.ZipOutEntry
import com.nzd.antigravitypanel.data.backup.packZip
import com.nzd.antigravitypanel.data.backup.unpackZip

/** 快照文件本身不可用（不是 zip、缺文件、格式太新、解析失败）。 */
class CloudSnapshotException(message: String) : Exception(message)

/**
 * 快照编解码：zip 里只放一个 [ENTRY_NAME]，内容是一份紧凑 JSON。
 *
 * 用 zip 是为了压掉对局 / 详情 JSON 里大量重复的字段名 —— 这是上传流量的主要部分。
 * 复用数据包那套 `packZip/unpackZip`（内存解包、128MB 上限、按 basename 认条目），
 * 不新增压缩依赖。
 */
object CloudSnapshotCodec {

    const val ENTRY_NAME = "snapshot.json"

    fun encode(snapshot: CloudSnapshot): ByteArray {
        validate(snapshot)
        val json = CloudSyncJson.encodeToString(CloudSnapshot.serializer(), snapshot)
        return packZip(listOf(ZipOutEntry(ENTRY_NAME, json.encodeToByteArray())))
    }

    /** @throws CloudSnapshotException 解不开 / 缺文件 / 不是本应用快照 / 版本太新 */
    fun decode(bytes: ByteArray): CloudSnapshot {
        val files = try {
            unpackZip(bytes)
        } catch (e: IllegalArgumentException) {
            throw CloudSnapshotException("快照文件损坏：${e.message ?: "不是有效的 zip"}")
        }
        val raw = files[ENTRY_NAME] ?: throw CloudSnapshotException("快照里缺少 $ENTRY_NAME")
        val text = raw.decodeToString().removePrefix("\uFEFF")
        val snapshot = try {
            CloudSyncJson.decodeFromString(CloudSnapshot.serializer(), text)
        } catch (e: IllegalArgumentException) {
            throw CloudSnapshotException("快照解析失败：${e.message ?: "格式不正确"}")
        }
        validate(snapshot)
        return snapshot
    }

    fun validate(snapshot: CloudSnapshot) {
        if (snapshot.app != CLOUD_SNAPSHOT_APP) {
            throw CloudSnapshotException("这不是《反重力数据面板》的快照")
        }
        if (snapshot.kind != CLOUD_SNAPSHOT_KIND) {
            throw CloudSnapshotException("不支持的快照类型：${snapshot.kind}")
        }
        if (snapshot.format > CLOUD_SNAPSHOT_FORMAT) {
            throw CloudSnapshotException("快照是 v${snapshot.format} 格式，当前版本只认到 v$CLOUD_SNAPSHOT_FORMAT")
        }
        if (!CloudSyncRules.isDeviceId(snapshot.deviceId)) {
            throw CloudSnapshotException("快照缺少有效的设备 ID")
        }
    }
}
