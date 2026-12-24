package com.nzd.antigravitypanel.data.cloud

import com.nzd.antigravitypanel.data.backup.BackupMatch
import com.nzd.antigravitypanel.data.backup.BackupMatchDetail
import kotlinx.serialization.encodeToString

/**
 * 纯合并规则。所有函数都不读时钟、不碰存储 —— 宿主测试直接验「交换 / 结合 / 幂等」。
 *
 * 状态（设置、账号、凭证）用每键 LWW：`(t, 来源设备 o, 值)` 字典序最大者胜。
 * 对局与详情是服务端数据的本地档案：按 roomId 并集，同一条取「更完整」的那份，
 * 决胜链走到最后是整条 JSON 的字典序，保证任何设备、任何顺序合并结果相同。
 */
object CloudMerge {

    /** 两条 entry 取胜者；null 表示这一侧没有这个键。 */
    fun betterEntry(a: SyncEntry?, b: SyncEntry?): SyncEntry? {
        if (a == null) return b
        if (b == null) return a
        val cmp = compareValuesBy(a, b, { it.t }, { it.o }, { it.v ?: "" })
        return if (cmp >= 0) a else b
    }

    /** 把 [remote] 的条目并入 [local]（每个键取 betterEntry），不改动入参。 */
    fun mergeEntryMaps(
        local: Map<String, SyncEntry>,
        remote: Map<String, SyncEntry>,
    ): Map<String, SyncEntry> {
        if (remote.isEmpty()) return local
        val merged = LinkedHashMap<String, SyncEntry>(local.size + remote.size)
        merged.putAll(local)
        for ((key, entry) in remote) {
            merged[key] = betterEntry(merged[key], entry) ?: entry
        }
        return merged
    }

    /**
     * 同一条对局的「更完整」判定：
     * 已完成 > 未完成 → 结束时间 finTime 大 → 分数高 → 抓取时间新 → 时长 → 开局时间 →
     * 整条 JSON 字典序（最后一道只用来保证全序）。
     */
    fun betterMatch(a: BackupMatch, b: BackupMatch): BackupMatch {
        if (a.finished != b.finished) return if (a.finished) a else b
        val cmp = compareValuesBy(
            a,
            b,
            { it.finTime },
            { it.score },
            { it.syncedAtSec },
            { it.duration },
            { it.eventTimeSec },
            { CloudSyncJson.encodeToString(it) },
        )
        return if (cmp >= 0) a else b
    }

    /** 详情：有 payloadJson 的比没有的完整；其次看更新时间、Boss 口径、整条 JSON。 */
    fun betterDetail(a: BackupMatchDetail, b: BackupMatchDetail): BackupMatchDetail {
        val aHas = a.payloadJson != null
        val bHas = b.payloadJson != null
        if (aHas != bHas) return if (aHas) a else b
        val cmp = compareValuesBy(
            a,
            b,
            { it.updatedAtSec },
            { it.selfBossDamage },
            { it.teamBossDamage },
            { it.rivalBossDamage },
            { CloudSyncJson.encodeToString(it) },
        )
        return if (cmp >= 0) a else b
    }

    /** 按 roomId 并集；返回按 roomId 排序的列表，方便快照内容稳定。 */
    fun mergeMatchLists(local: List<BackupMatch>, remote: List<BackupMatch>): List<BackupMatch> {
        val merged = LinkedHashMap<String, BackupMatch>()
        for (m in local) {
            if (m.roomId.isBlank()) continue
            merged[m.roomId] = merged[m.roomId]?.let { betterMatch(it, m) } ?: m
        }
        for (m in remote) {
            if (m.roomId.isBlank()) continue
            merged[m.roomId] = merged[m.roomId]?.let { betterMatch(it, m) } ?: m
        }
        return merged.entries.sortedBy { it.key }.map { it.value }
    }

    /** 按 roomId 并集；返回按 roomId 排序的列表。 */
    fun mergeDetailLists(
        local: List<BackupMatchDetail>,
        remote: List<BackupMatchDetail>,
    ): List<BackupMatchDetail> {
        val merged = LinkedHashMap<String, BackupMatchDetail>()
        for (d in local) {
            if (d.roomId.isBlank()) continue
            merged[d.roomId] = merged[d.roomId]?.let { betterDetail(it, d) } ?: d
        }
        for (d in remote) {
            if (d.roomId.isBlank()) continue
            merged[d.roomId] = merged[d.roomId]?.let { betterDetail(it, d) } ?: d
        }
        return merged.entries.sortedBy { it.key }.map { it.value }
    }
}
