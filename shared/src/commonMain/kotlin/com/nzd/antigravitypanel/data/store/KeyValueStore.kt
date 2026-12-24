package com.nzd.antigravitypanel.data.store

/**
 * 少量键值持久化。cookie 是账号凭证，所以实现端必须加密（Android 用 EncryptedSharedPreferences）。
 *
 * 只放 String：这个项目要存的就两类东西——cookie 原文和几个设置项，
 * 为它们引入一整套类型转换器不划算。
 */
interface KeyValueStore {
    suspend fun read(key: String): String?

    suspend fun write(key: String, value: String)

    suspend fun remove(key: String)

    /**
     * **同步**读一次。
     *
     * 存在的唯一理由：有些值必须在**第一帧之前**就拿到。概览的状态卡要是靠
     * [read] 去取缓存，冷启动一定会先用默认状态画一帧「未输入」，
     * 等协程跑完才跳成缓存里的「已识别」——用户看着就是"状态丢了又回来了"。
     *
     * 代价是它**不能自己去初始化实例**（那要读磁盘，不能在合成期间干），
     * 所以平台侧必须先跑一次预热（Android 上是 `primeKeyValueStore()`，
     * 由 `MainActivity` 在 `setContent` 之前调用）；没预热就返回 null，
     * 调用方退回 [read] 那条异步路径。
     */
    fun peek(key: String): String?
}

/** 平台实现。Android 侧依赖 Context，所以只能放在 androidMain。 */
expect fun createKeyValueStore(): KeyValueStore

object StoreKey {
    /** cookie 原文。存原文而不是解析后的字段，这样以后改解析规则老数据也能受益。 */
    const val COOKIE_RAW = "cookie_raw"

    /** 小程序账号注册表（`SavedAccount` 数组的 JSON），与当前账号的 cookie 镜像分开保存。 */
    const val ACCOUNTS_V1 = "accounts_v1"

    /** 当前小程序账号的 openid；账号表存在后，不再从 [COOKIE_RAW] 迁移账号。 */
    const val ACTIVE_ACCOUNT_OPENID = "active_account_openid"

    /** 旧版全局账号缓存是否已认领进账号命名空间；防止后续账号误拿第一份旧缓存。 */
    const val ACCOUNT_CACHE_MIGRATED = "account_cache_migrated"

    /** 本地保留月数，0 表示无上限。 */
    const val RETENTION_MONTHS = "retention_months"

    /** 主题设置：强调色（ARGB int，0 = 默认，由系统动态色 / 默认配色决定）。 */
    const val THEME_KEY_COLOR = "theme_key_color"

    /** 主题设置：色彩风格（miuix `ThemePaletteStyle` 序号，默认 0 = TonalSpot）。 */
    const val THEME_PALETTE_STYLE = "theme_palette_style"

    /** 主题设置：色彩标准（miuix `ThemeColorSpec` 序号，默认 0 = Spec2021）。 */
    const val THEME_COLOR_SPEC = "theme_color_spec"

    /** 主题设置：纯黑背景（Monet + 深色时生效）。**只有 "1" 才是开**。 */
    const val THEME_PURE_BLACK = "theme_pure_black"

    /** 界面缩放（0.8–1.1，默认 1.0），存 Float 字符串。 */
    const val PAGE_SCALE = "page_scale"

    /** 预测性返回手势开关。**只有 "0" 才是关**——默认开。 */
    const val PREDICTIVE_BACK_ENABLED = "predictive_back_enabled"

    /** 页面切换手势模式（0 = 默认，1 = 跨轴拦截）。 */
    const val PAGER_GESTURE_MODE = "pager_gesture_mode"

    /** 主题模式，取值见 [com.nzd.antigravitypanel.ui.theme.ColorMode]。 */
    const val COLOR_MODE = "color_mode"

    /**
     * 模糊总开关（设置 → 主题设置 → 界面 → 模糊）。**只有 "0" 才是关**——默认开。
     *
     * 管的是顶栏 / 底栏 / 弹窗玻璃的模糊；关掉后全站玻璃组件退化成纯色表面。
     * 以前它只是 AppContent 里的一个内存开关，重启就回到开；引导的基础设置页
     * 把它当正式偏好改了，所以从 0.2.5 起落盘。
     */
    const val BLUR_ENABLED = "blur_enabled"

    /**
     * 首次启动引导的「版权及免责声明」同意版本号，无记录 = 未同意 = 启动走引导。
     * 口径见 [com.nzd.antigravitypanel.data.settings.OnboardingConsent]。
     */
    const val ONBOARDING_CONSENT_VERSION = "onboarding_consent_version"

    /** 自动刷新间隔（分钟）。0 表示"每次打开时刷新"。 */
    const val AUTO_REFRESH_MINUTES = "auto_refresh_minutes"

    /** 预测返回时二级页的最大横移距离（百分比），0..100。 */
    const val PREDICTIVE_BACK_TRANSLATION = "predictive_back_translation"

    /**
     * 预测返回最大横移距离的默认值（百分比）。
     * 与 [com.nzd.antigravitypanel.ui.component.DEFAULT_PREDICTIVE_BACK_TRANSLATION_PERCENT] 是同一个数。
     */
    const val PREDICTIVE_BACK_TRANSLATION_DEFAULT = 40

    /** 置顶的 roomId 集合，逗号分隔。 */
    const val PINNED_ROOMS = "pinned_rooms"

    /** 收藏的 roomId 集合，逗号分隔。 */
    const val FAVORITE_ROOMS = "favorite_rooms"

    /**
     * 地图分布页「按赛季筛选」——**猎场**勾了哪几个赛季，逗号分隔的 key（`S0`…）。
     * 猎场和塔防各存一份（要能分别筛），见 `data.settings.MapSeasonFilter`。
     * 不存在 = 从没设过 = 全选。
     */
    const val MAP_SEASON_FILTER_HUNT = "map_season_filter_hunt"

    /** 同上，塔防那份。 */
    const val MAP_SEASON_FILTER_TOWER = "map_season_filter_tower"

    /**
     * 地图分布页「仅显示未毕业的地图」开关。**只有 "1" 才是开**（默认关）。
     *
     * 和赛季勾选不一样，这个开关不分模式：它表达的是"我只想看还差东西的图"，
     * 换个 Tab 还该是同一个意图。
     */
    const val MAP_HIDE_COMPLETED = "map_hide_completed"

    /**
     * 地图分布页「官方统计」的缓存（`data.repo.MapStatsCache` 的 JSON）。
     *
     * 缓存它才不会在冷启动同步的那几秒里先摆一份本地场次（和小程序对不上的那个数）。
     * 里面只有地图 id 和场次，不含凭证，放在这个加密存储里只是图省事。
     */
    const val MAP_STATS_CACHE = "map_stats_cache"

    /**
     * 地图分布页掉落物的缓存（`data.repo.MapDropsCache` 的 JSON）。
     *
     * 理由同 [MAP_STATS_CACHE]：卡片背面的收集进度不该因为"凭证还没挂上"
     * 先显示一句「还没有设置 cookie」。
     */
    const val MAP_DROPS_CACHE = "map_drops_cache"

    /**
     * 金品掉落记录（`data.repo.DropLogCache` 的 JSON）。
     *
     * 和上面两份同一条理由：二级页一打开就该有东西看，不能先空一屏再"唰"地填上。
     * 它同时也是断网时唯一还能看到的内容 —— 掉落记录不像对局列表那样存了本地库。
     */
    const val DROP_LOG_CACHE = "drop_log_cache"

    /**
     * 周报缓存（`data.repo.WeeklyReportCache` 的 JSON）。
     *
     * 和上面几份同一条理由，但多一条：它带着 `dtstatdate`，**跨周之后必须作废**
     * —— 顶栏写着第 44 周、内容却是第 43 周的，比空着更糟。
     */
    const val WEEKLY_REPORT_CACHE = "weekly_report_cache"

    /**
     * 最近一次 JSON 导入的摘要文案，同时兼作"有没有导入过"的标志位。
     * 存文案而不是布尔 + 数字：设置页要显示它，概览页只要判断它在不在。
     */
    const val JSON_IMPORT_SUMMARY = "json_import_summary"

    /**
     * 概览页缓存（[com.nzd.antigravitypanel.data.repo.OverviewCache] 的 JSON）。
     *
     * 里面只有场次数字、近五场统计和活动列表，不含 cookie 原文——
     * 它和 cookie 共用同一个加密存储只是图省事，不是因为它需要加密。
     */
    const val OVERVIEW_CACHE = "overview_cache"

    /**
     * 签到看板缓存（`data.signin.SignInCache` 的 JSON）。
     * 冷启动先把上一次的数字摆回去，避免签到卡先空一拍。
     */
    const val SIGNIN_CACHE = "signin_cache"

    /**
     * 自动签到的去重标记，值形如 `20260921|openid`。
     * 同一天同一个号只自动试一次，登出时和 [SIGNIN_CACHE] 一起清掉。
     */
    const val SIGNIN_AUTO_MARK = "signin_auto_mark"

    /**
     * 「打开APP自动签到」开关。**只有 "0" 才是关**——默认开，
     * 见 [com.nzd.antigravitypanel.data.settings.UserSettings.setAutoSignIn]。
     */
    const val SIGNIN_AUTO = "signin_auto"

    /**
     * 「打开APP自动领取任务中心奖励」开关。**只有 "0" 才是关**——默认开。
     *
     * 和游戏中心那个默认关不一样，理由同样是接口性质：任务中心这个领取接口
     * **一次只领传进去的那一个任务**（`groupID + taskID`），而游戏中心的
     * `exchange-all-gifts` 是批量的。前者等价于"每天领一次该领的东西"。
     */
    const val WELFARE_TASK_AUTO_CLAIM = "welfare_task_auto_claim"

    /**
     * 任务中心自动领取的去重标记，值形如 `20260929|openid|65928,65929`。
     *
     * 前两段是「日期|openid」，和 [SIGNIN_AUTO_MARK] 一个套路；末尾是这一天
     * **已经领过**的 taskId 集合。之所以要记到任务粒度：每日任务和每周任务
     * 不是同时达成的——早上只领到每日那一个，晚上每周那个达成时必须还能再领一次，
     * 按天整段去重会把第二次吞掉。
     */
    const val WELFARE_TASK_AUTO_MARK = "welfare_task_auto_mark"

    /**
     * QQ（含 TIM）登录 cookie 原文，**和 [COOKIE_RAW] 是两套凭证**。
     *
     * 存在同一个加密存储里只是图省事——它同样是账号凭证，必须加密，
     * 而且比小程序那串更敏感（能直接操作 QQ 侧的业务）。
     */
    const val QQ_COOKIE_RAW = "qq_cookie_raw"

    /** 游戏中心周签到的缓存（[com.nzd.antigravitypanel.data.qq.QqGiftCache] 的 JSON）。 */
    const val QQ_GIFT_CACHE = "qq_gift_cache"

    /** 游戏中心自动领取的去重标记，值形如 `20260921|uin`。 */
    const val QQ_GIFT_AUTO_MARK = "qq_gift_auto_mark"

    /** 游戏中心「自动领取」开关。1 = 开。 */
    const val QQ_GIFT_AUTO_CLAIM = "qq_gift_auto_claim"

    /**
     * 「打开 Reqable」用的深度链接（形如 `shortx://run?id=DA-…`）。
     *
     * 为什么是用户自己填的：抓包工具本身没有公开 scheme，能起来的是 ShortX 那类
     * 自动化外壳。这串 Uri 只和**这台设备**有关（谁装了什么、动作 id 是多少），
     * 所以放在设备级键里，不跟账号走。
     */
    const val QQ_DEEPLINK_REQABLE = "qq_deeplink_reqable"

    /** 同上，「打开 QQ游戏中心」用的深度链接。 */
    const val QQ_DEEPLINK_GAME_CENTER = "qq_deeplink_game_center"

    /**
     * 心悦登录凭证原文（`T-OPENID` / `T-ACCESS-TOKEN`）。
     *
     * **第三套凭证**，和 [COOKIE_RAW]、[QQ_COOKIE_RAW] 互不相干。
     * 存在同一个加密存储里同样只是图省事——它能直接操作心悦账号的业务。
     */
    const val XINYUE_CREDENTIAL_RAW = "xinyue_credential_raw"

    /** 悦享卡状态的缓存（[com.nzd.antigravitypanel.data.xinyue.XinyueCardCache] 的 JSON）。 */
    const val XINYUE_CARD_CACHE = "xinyue_card_cache"

    /** 悦享卡自动领取的去重标记，值形如 `20260921|openid`。 */
    const val XINYUE_AUTO_MARK = "xinyue_auto_mark"

    /**
     * 悦享卡「自动领取」开关。**只有 "0" 才是关**——默认开，
     * 见 [com.nzd.antigravitypanel.data.settings.UserSettings.setAutoClaimXinyueGift]。
     */
    const val XINYUE_AUTO_CLAIM = "xinyue_auto_claim"

    /**
     * 超核组队活动的网址（每期不同，用户手动粘）。
     *
     * 它是这一套功能的**入口**：活动号（actId）、gid、以及抽奖/签到按钮的 flow id
     * 全部要从这个网址对应的活动页配置里读出来，所以它和凭证一样必须持久化。
     */
    const val SUPERCORE_ACTIVITY_URL = "supercore_activity_url"

    /**
     * 超核组队活动的请求头凭证（`T-OPENID` / `T-ACCESS-TOKEN` / `T-APPID`）。
     *
     * ⚠️ **第四套凭证**，和 [COOKIE_RAW]、[QQ_COOKIE_RAW]、[XINYUE_CREDENTIAL_RAW] 都不通用：
     * 它走 QQ 互联登录（appid 101813972），服务端会校验 appid，
     * 心悦悦享卡那对 header（appid 101484782）拿过来会直接 `appid校验不通过`。
     */
    const val SUPERCORE_CREDENTIAL_RAW = "supercore_credential_raw"

    /** 超核活动页配置解析出来的按钮/flow 计划（`SupercorePlan` 的 JSON），避免每次冷启动都去抓页面。 */
    const val SUPERCORE_PLAN_CACHE = "supercore_plan_cache"

    /** 超核活动的今日状态缓存（`SupercoreStatus` 的 JSON）。 */
    const val SUPERCORE_CACHE = "supercore_cache"

    /** 旧版本的本机抽奖历史。新版本改用官方「领奖记录」，保留键名只为兼容旧备份。 */
    const val SUPERCORE_DRAW_HISTORY = "supercore_draw_history"

    /**
     * 超核「打开APP自动签到、领奖并抽奖」开关。**只有 "0" 才是关**——默认开
     * （默认开的理由见 `UserSettings.setAutoSupercore`）。
     */
    const val SUPERCORE_AUTO = "supercore_auto"

    /** 选中的角色（`game_open_id|partition_id|role_id`），多角色账号用。 */
    const val SUPERCORE_ROLE_KEY = "supercore_role_key"

    /** 「概览页顶栏显示账号信息」开关。**只有 "0" 才是关**——默认开。 */
    const val TOP_BAR_ACCOUNT = "top_bar_account"

    /**
     * 「概览页隐藏除小程序外的签到」开关。**只有 "1" 才是开**——默认关。
     *
     * 只影响概览那张签到卡的展示：QQ 周签到 / 悦享卡 / 超核组队三行在概览里收起，
     * 二级页「每日签到」照旧全部显示。纯展示层过滤，不影响任何一个签到请求。
     */
    const val OVERVIEW_HIDE_EXTRA_SIGNIN = "overview_hide_extra_signin"

    /**
     * 概览页「每日签到」卡片显示哪几块签到（`OverviewSignInItem` 名字逗号分隔）。
     *
     * `null` = 从没设置过（读旧键 [OVERVIEW_HIDE_EXTRA_SIGNIN] 兼容）；`""` = 四块全不显示。
     * 旧键继续按「是否只剩小程序」派生写入，供旧版本 / 旧备份回退用。
     */
    const val OVERVIEW_SIGNIN_ITEMS = "overview_signin_items"

    /**
     * 「代理模式」的**一次性**标记，存在即代表"下一次冷启动要保护一轮"。
     *
     * ⚠️ 它**不是**普通的持久化开关，别照 [SIGNIN_AUTO] 那套"没写过就是开"来读：
     * 这里没写过就是**关**（默认不暂停）。写盘的唯一目的是让"下一次冷启动"
     * 知道要跳过一次自动签到——因为冷启动那一发请求发生在任何 UI 出现之前，
     * 靠内存态根本拦不住（见 `UserSettings.restore`）。
     */
    const val WIKI_PROXY_MODE = "wiki_proxy_mode"

    /**
     * 「用综合分替换经济转化」开关。**只有 "0" 才是关**——默认开。
     *
     * 见 [com.nzd.antigravitypanel.data.settings.UserSettings.setCompositeScore]。
     */
    const val COMPOSITE_SCORE = "composite_score"

    /**
     * 「积分显示单位」：哪几个页面用万。逗号分隔的 [com.nzd.antigravitypanel.data.settings.ScoreUnitTarget] 名字。
     *
     * ⚠️ **键不存在 ≠ 空串**：不存在 = 从没设过 = 用默认值（历史 / 概览用万），
     * 空串 = 用户把所有勾都取消了 = 全部显示完整数字。
     */
    const val SCORE_WAN_TARGETS = "score_wan_targets"

    /**
     * Build 计划（[com.nzd.antigravitypanel.data.build.BuildPlan] 的 JSON）。
     *
     * 玩家自己记的"我要给哪把枪刷哪四个插件"，纯本地、服务端没有这个概念。
     * 放在这个加密存储里只是图省事——它该是持久的，但并不敏感。
     */
    const val BUILD_PLAN = "build_plan"

    /**
     * 「在历史战绩页隐藏机甲战对局」开关。**只有 "0" 才是关**——默认开。
     *
     * 只作用于历史战绩的列表（`HistoryViewModel.filtered`），概览页的今日机甲战卡片
     * 和每日简报照旧统计——机甲局本来就多，混在战绩里把猎场 / 塔防冲掉了。
     */
    const val HIDE_MECHA_IN_HISTORY = "hide_mecha_in_history"

    /**
     * 概览页「在线时长」卡当前展示的内容：[...OnlineCardContent] 的名字。
     * 不存在 / 认不出来 = 默认 `PLAYTIME`（在线时长）。
     */
    const val OVERVIEW_ONLINE_CARD = "overview_online_card"

    /**
     * 概览页「小目标」配置（[com.nzd.antigravitypanel.data.settings.SmallGoal.encode] 的
     * `mapId|type|target`）。不存在 = 还没设过小目标（卡片退回在线时长）。
     */
    const val OVERVIEW_SMALL_GOAL = "overview_small_goal"

    /**
     * 周报里那个「赛季等级」的缓存，值形如 `2026-11-02|155`（周报的 `dtstatdate` + 等级）。
     *
     * 顶栏那个 `LV.n` 原本只读 `center.mweapon.list`，可那个接口的 `level` 是
     * **上一次武器事件时的快照**，常年滞后（2026-11-11 抓包里还停在 11-03 的 148，
     * 而同时的周报已经是 155）。周报每周才跑一次批，所以按 `dtstatdate` 缓存，
     * 一周只多打一个请求。
     */
    const val WEEKLY_SEASON_LEVEL = "weekly_season_level"

    /**
     * 应用宝渠道扫码设备身份：32 位十六进制 GUID 与 36 位十六进制 QIMEI36。
     *
     * PC 2.0.3 起扫码设备必须每台独立且**长期稳定**（旧版全局共享的 qimei36 已被风控
     * 拉黑；每次重新生成"新设备"本身也是风控信号）。用设备级键保存，不跟账号走——
     * 同一台手机、同一个应用宝设备，切账号也只该是一台设备。
     */
    const val YYB_DEVICE_GUID = "yyb_device_guid"
    const val YYB_DEVICE_QIMEI36 = "yyb_device_qimei36"

    // ---- 云同步（坚果云 WebDAV）。全是设备级键，永不进入同步白名单 ----

    /** 云同步总开关，只有 "1" 才是开。 */
    const val CLOUD_ENABLED = "cloud_enabled"

    /** WebDAV 服务器地址，默认坚果云 `https://dav.jianguoyun.com/dav/`。 */
    const val CLOUD_URL = "cloud_url"

    /** WebDAV 账号（坚果云注册邮箱）。 */
    const val CLOUD_USER = "cloud_user"

    /** WebDAV 应用密码（不是登录密码），存在加密 prefs 里，不上传、不进日志。 */
    const val CLOUD_PASS = "cloud_pass"

    /** 远端目录（相对服务器地址），默认 `AntigravityPanel`。 */
    const val CLOUD_REMOTE_DIR = "cloud_remote_dir"

    /** 自动同步周期（天）：1 / 3 / 7，默认 7。 */
    const val CLOUD_FREQ_DAYS = "cloud_freq_days"

    /** 仅 Wi-Fi 连接时自动同步，默认开；手动同步不受限。 */
    const val CLOUD_WIFI_ONLY = "cloud_wifi_only"

    /** 是否同步登录凭证（账号表 + 各套 Cookie）。默认关。 */
    const val CLOUD_SYNC_CREDENTIALS = "cloud_sync_credentials"

    /** 每设备在远端保留最近几份快照：3/5/10/20/30/40/50，或 0 = 全部保留（不删旧文件）。 */
    const val CLOUD_KEEP_SNAPSHOTS = "cloud_keep_snapshots"

    /** 上次成功同步时上传快照里的对局数（给「上次结果」行显示）。 */
    const val CLOUD_LAST_MATCH_COUNT = "cloud_last_match_count"

    /** 上次成功同步时上传快照里的对局详情数。 */
    const val CLOUD_LAST_DETAIL_COUNT = "cloud_last_detail_count"

    /** 本机设备 ID（32 位小写十六进制），首次启用同步时生成。 */
    const val CLOUD_DEVICE_ID = "cloud_device_id"

    /** 上次成功同步的 epoch 秒。 */
    const val CLOUD_LAST_SYNC_AT = "cloud_last_sync_at"

    /** 上次尝试同步的 epoch 秒（失败也记，用于自动重试退避）。 */
    const val CLOUD_LAST_ATTEMPT_AT = "cloud_last_attempt_at"

    /** 连续失败次数。 */
    const val CLOUD_FAIL_COUNT = "cloud_fail_count"

    /** 下次允许自动重试的 epoch 秒。 */
    const val CLOUD_NEXT_RETRY_AT = "cloud_next_retry_at"

    /** 上次同步失败的原因（给界面显示，不含密码）。 */
    const val CLOUD_LAST_ERROR = "cloud_last_error"

    /**
     * 同步元数据（`CloudSyncModels.SyncMeta` 的 JSON）：每个可同步键的 `(t, o, v)`、
     * 账号表按 openid 拆开的条目与墓碑。它本身在设备级键里，不参与同步。
     */
    const val CLOUD_SYNC_META = "cloud_sync_meta"
}
