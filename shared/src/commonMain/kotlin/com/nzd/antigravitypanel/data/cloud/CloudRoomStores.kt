package com.nzd.antigravitypanel.data.cloud

import com.nzd.antigravitypanel.data.db.MatchBossStatDao
import com.nzd.antigravitypanel.data.db.MatchBossStatEntity
import com.nzd.antigravitypanel.data.db.MatchDao
import com.nzd.antigravitypanel.data.db.MatchEntity

/**
 * 同步层只需要对局 / 详情的这两个操作。收窄成接口是为了宿主测试不依赖 Room 生成的 DAO
 * （`BackupRoundTripTest` 里那套整接口假实现太重）。
 */
interface CloudMatchStore {
    suspend fun all(ownerOpenId: String): List<MatchEntity>
    suspend fun upsertAll(rows: List<MatchEntity>)
}

interface CloudDetailStore {
    suspend fun all(ownerOpenId: String): List<MatchBossStatEntity>
    suspend fun upsertAll(rows: List<MatchBossStatEntity>)
}

class RoomCloudMatchStore(private val dao: MatchDao) : CloudMatchStore {
    override suspend fun all(ownerOpenId: String): List<MatchEntity> = dao.all(ownerOpenId)
    override suspend fun upsertAll(rows: List<MatchEntity>) = dao.upsertAll(rows)
}

class RoomCloudDetailStore(private val dao: MatchBossStatDao) : CloudDetailStore {
    override suspend fun all(ownerOpenId: String): List<MatchBossStatEntity> = dao.all(ownerOpenId)
    override suspend fun upsertAll(rows: List<MatchBossStatEntity>) = dao.upsertAll(rows)
}
