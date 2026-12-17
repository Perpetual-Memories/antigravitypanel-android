package com.nzd.antigravitypanel.data.store

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.nzd.antigravitypanel.requireContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.KeyStore

/**
 * [KeyValueStore] 的 Android 实现：EncryptedSharedPreferences。
 *
 * 值是 AES256-GCM 加密的，key 也加密（这是它比普通 SharedPreferences 慢的原因，
 * 但我们一秒读写不了几次）。
 *
 * 初始化要走磁盘（生成/读取 MasterKey），所以第一次拿到实例可能耗时几十毫秒，
 * 用 [Mutex] 串行化懒加载，避免并发时创建两遍。
 */
private const val PREF_FILE_NAME = "antigravity_secure"

/** 记录当前生效的主密钥别名的普通 prefs（只在极端兜底路径写，不含任何敏感数据）。 */
private const val META_PREFS_NAME = "antigravity_secure_meta"
private const val KEY_MASTER_KEY_ALIAS = "master_key_alias"

/** androidx.security.crypto 默认主密钥别名（历史版本一直用它，正常路径保持原样）。 */
private const val DEFAULT_MASTER_KEY_ALIAS = "_androidx_security_master_key_"

private val lock = Mutex()
private val blockingLock = Any()

@Volatile
private var prefs: SharedPreferences? = null

/**
 * 建加密存储，主密钥失效时自愈重建。
 *
 * 触发场景（真机实测：HyperOS 清除应用数据后冷启动）：
 * - `KeyStoreException: the master key android-keystore://_androidx_security_master_key_ exists but is unusable`
 * - `KeyPermanentlyInvalidatedException: Key permanently invalidated`
 * 清除应用数据会删掉 prefs 文件，但 Android Keystore 里残留的旧主密钥可能仍然存在且已不可用；
 * EncryptedSharedPreferences.create 会一直失败，旧代码让它直接抛到调用方（MapSeasonFilter.restore 等）→ 崩溃。
 *
 * 策略：
 * 1. 先用已有/默认别名走正常创建（旧数据完好时零影响）；
 * 2. 失败：旧密文已不可能解开，删掉旧 prefs 文件与坏掉的主密钥，用原别名重建一次；
 * 3. 仍失败（个别 ROM 删不掉 Keystore 条目）：换一颗全新别名的密钥重建，别名记进普通 meta prefs，
 *    下次冷启动优先用这颗新密钥。
 */
private fun buildPreferences(): SharedPreferences {
    val context = requireContext()
    val meta = context.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE)
    val savedAlias = meta.getString(KEY_MASTER_KEY_ALIAS, null)
    val preferredAlias = savedAlias?.takeIf { it.isNotBlank() } ?: DEFAULT_MASTER_KEY_ALIAS

    // 1) 正常路径：用已有的 key 解密旧数据
    runCatching { createEncrypted(context, preferredAlias) }.getOrNull()?.let { return it }

    // 2) 失效自愈：清掉读不出来的旧文件与旧主密钥，原地重建
    runCatching { context.deleteSharedPreferences(PREF_FILE_NAME) }
    runCatching { deleteKeystoreAlias(preferredAlias) }
    if (preferredAlias != DEFAULT_MASTER_KEY_ALIAS) {
        runCatching { deleteKeystoreAlias(DEFAULT_MASTER_KEY_ALIAS) }
    }
    runCatching { createEncrypted(context, preferredAlias) }.getOrNull()?.let {
        runCatching { meta.edit().remove(KEY_MASTER_KEY_ALIAS).commit() }
        return it
    }

    // 3) 旧别名删不掉：换一颗全新别名的密钥（prefs 文件上一步已清掉），别名落普通 meta 供下次优先使用
    val freshAlias = "${DEFAULT_MASTER_KEY_ALIAS}_${System.currentTimeMillis()}"
    val created = createEncrypted(context, freshAlias)
    runCatching { meta.edit().putString(KEY_MASTER_KEY_ALIAS, freshAlias).commit() }
    return created
}

private fun createEncrypted(context: Context, alias: String): SharedPreferences {
    val masterKey = MasterKey.Builder(context, alias)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()
    return EncryptedSharedPreferences.create(
        context,
        PREF_FILE_NAME,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
}

private fun deleteKeystoreAlias(alias: String) {
    val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
}

/**
 * 取共享实例；建不起来（自愈也失败的极端情况）时返回 null，由调用方退化成空读 / 不写，
 * 保证存储层的任何 Keystore 异常都不会再把界面协程带崩。
 */
private suspend fun preferencesOrNull(): SharedPreferences? {
    prefs?.let { return it }
    return lock.withLock {
        prefs ?: withContext(Dispatchers.IO) {
            runCatching { buildPreferences() }.getOrNull()?.also { prefs = it }
        }
    }
}

/**
 * 预热加密存储：把实例建好，之后 [KeyValueStore.peek] 才能同步读到东西。
 *
 * 必须在 `setContent` **之前**调用（`MainActivity.onCreate` 里），也就是启动画面
 * 还盖着的时候——这一下要读磁盘（MasterKey + 解密整个 prefs 文件），
 * 放进合成阶段就会卡住第一帧。
 *
 * 失败只是退化成"缓存读不到"，概览会走回异步那条路，不会崩，所以吞掉异常。
 */
fun primeKeyValueStore() {
    if (prefs != null) return
    synchronized(blockingLock) {
        if (prefs == null) prefs = runCatching { buildPreferences() }.getOrNull()
    }
}

actual fun createKeyValueStore(): KeyValueStore = AndroidKeyValueStore()

private class AndroidKeyValueStore : KeyValueStore {
    /**
     * 同步读。没预热过（[primeKeyValueStore] 还没跑或失败了）就返回 null——
     * 不能在这里临时去建实例，那会把磁盘 I/O 搬进合成阶段。
     */
    override fun peek(key: String): String? {
        val target = prefs ?: return null
        return runCatching { target.getString(key, null) }.getOrNull()
    }

    override suspend fun read(key: String): String? = withContext(Dispatchers.IO) {
        // 解密也可能在读写途中失效（密钥被系统吊销/用户改锁屏）：一律兜成 null，不让异常穿出存储层。
        runCatching { preferencesOrNull()?.getString(key, null) }.getOrNull()
    }

    override suspend fun write(key: String, value: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                preferencesOrNull()?.edit()?.putString(key, value)?.apply()
            }
            Unit
        }
    }

    override suspend fun remove(key: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                preferencesOrNull()?.edit()?.remove(key)?.apply()
            }
            Unit
        }
    }
}
