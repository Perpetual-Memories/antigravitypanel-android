// 反重力数据面板 · Android 外壳模块
// 只负责 Activity / Manifest / 主题资源，业务与 UI 全部在 :shared

import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(projects.shared)
    implementation(libs.androidx.activity)
    // 开屏动画：installSplashScreen() 把启动主题切回 postSplashScreenTheme，
    // setKeepOnScreenCondition 卡住第一帧绘制直到动画播完（v31+ 底层是系统启动窗口）
    implementation(libs.androidx.core.splashscreen)
}

android {
    buildToolsVersion = "37.0.0"
    compileSdk {
        // CMP 1.13 / Miuix 0.9.5 依赖的 androidx.compose 1.13.0 要求 compileSdk >= 37.1
        version = release(37) {
            minorApiLevel = 2
        }
    }
    namespace = "com.nzd.antigravitypanel"
    defaultConfig {
        applicationId = "com.nzd.antigravitypanel"
        minSdk = 33
        targetSdk = 36
        // ⚠️ 版本号不是"本地累加"：在 GitHub 上还没有更新的 release 之前，
        // 这里只能是**已发布的最新版 + 1**（当前线上是 v0.2.4 → 这里是 0.2.5）。
        // 每发一个 release 就把两边一起 +1，别在本地连跳两级。
        //
        // ⚠️ 同一个 versionName 下要重新出一包时，**只推 versionCode**，别动 versionName：
        // 名字只跟着线上 release 走，改它就是提前透支下一个版本号。
        // 0.2.4 已经出过这些本地包：code 6（wiki）、7（顶栏账号 + HAR 导入）、
        // 8（积分显示单位 / 近五场新统计）、9（超核首版）、10（超核弹层 UI）、
        // 11（扫码页底栏间距 + TabRow）、12（扫码页两颗胶囊 + 反重力登录出码页）、
        // 13（胶囊图标 / 半宽折行 + 账号胶囊的下滑玻璃）、14–16（扫码/登录相关收尾）、
        // 17（超核：确认成团前置检查）、18（超核：user_attach + 网络繁忙重试 + 清陈旧文案）、
        // 19（超核：修 RoleSrv 解析导致的空角色 + 今日签到推断）、
        // 20（签到卡四态图标 + 设置 / 关于 / 概览顶栏换 Material 图标）、
        // 21（Build 计划：补上 3 把武器缺失的缩略图）、
        // 22（超核：领奖记录改用官方接口、去掉活动网址手动输入）。
        // ⚠️ 0.2.4 已于 2026-11-04 发布（tag v0.2.4 / code 22），本地从 0.2.5 起。
        // 0.2.5：23（每日简报：7 天日期条 + 四张统计卡 + 对局时间线）；
        //        24（去掉简报页刷新按钮 / 日期条加宽防省略号 / 修整页全 0：
        //            不再按 openid 筛对局 —— 凭证的 openid 与战绩的 vOpenID 不同口径）；
        //        25（时间轴连成一条线；模式分布卡加间隔点；四张卡各自可点：
        //            场次 / 活跃时段 / 模式分布开底部弹层，游戏时长弹 Snackbar）；
        //        26（时间线行距恢复到 16dp；连续同一张图只画一次缩略图）；
        //        27（场次弹层加「最多游玩」与灰底说明；活跃时段改名并去掉高峰行；
        //            折磨 I~VI 统一显示「折磨」；签到卡图标改 Demibold + 红叉；
        //            超核卡片去掉「立即领取并抽奖」）；
        //        28（超核弹层也去掉手动按钮，改由下拉签到页触发；账号胶囊第二行加 LV.n）；
        //        29（赛季等级改从 center.mweapon.list 的万象武器等级取 —— stats 里没有这个字段）；
        //        30（地图分布：补三件官方不下发的隐藏掉落物、新增「仅显示未毕业」筛选、
        //            修按压 Tilt 的翘角被相邻卡片遮挡）；
        //        31（地图分布：翻面旋转期间也抬层级 —— 不只是按着的时候）。
        //        32（地图分布：圆角裁剪移到旋转面自身，旋转不再露直角或被静止外框裁切）。
        //        33（地图分布：弃用内部必带静止 squircle 遮罩的 Card，彻底放开旋转面）。
        //        34（多账号管理：账号注册表 / 切换 / 添加，KV 按账号隔离；Room v4 对局与详情归属迁移）。
        //        35（文案收口：凭证说明不提 ACCOUNT ID、Cookie 引导把「无 root 扫码」提到第一条，
        //            积分单位标题写明「以万为单位显示」并去掉行内小字，导出/导入去副标题，
        //            PC 端下载改 2.0.0 且点击时自动复制提取码）。
        //        36（修 cookie 过期后概览状态卡仍显示「已识别」；修导入真实 HAR 提示
        //            「这个文件读不出 HAR 结构」—— 扫描器吃的是严格 Json，真实 HAR 的
        //            log.version / creator 等多余字段会被判成未知键）。
        //        37（周报：概览 / 猎场 / 塔防三块，走 weekly.report.* 那组接口；
        //            概览顶栏加进入口）。
        //        38（周报：入口移到每日简报页顶栏并用 Miuix Weeks 图标；补「本周收获」
        //            （开箱 / 碎片 / 欧皇时刻 / 彩蛋）、关键词、最佳搭档）。
        //        39（周报：加落盘缓存（跨周自动失效）；页头改白卡 + 自转头像 + 分区；
        //            标题改「第 N 周周报」；概览 / 收获重新排版；去掉全部分割线）。
        //        40（周报：碎片图标 52dp / 武器图标 60dp，文字列吃满剩余宽度）。
        //        41（周报彩蛋加边距、头像转速 20s→10s；修机甲局配装卡武器名被底边裁掉；
        //            设置「数据」加「在历史战绩页隐藏机甲战对局」（默认开）；
        //            顶栏等级取 mweapon 与周报 seasonEndLevel 的较大值）。
        //        42（关于页图标改 logo blend：去掉白底板，拿 ic_app_mark 当遮罩，
        //            用标题同一套 textureBlur 混合色刷色；外框仍是 88dp）。
        //        43（超核：签到打满后不再要求「今天已签到」，改看「今天这一轮领积分 +
        //            抽奖跑完了没」；签到 / 抽奖都到顶 → 概览那行固定显示
        //            「当期活动已完成」并持续打勾，重导 HAR / 凭证或新一期才重置）。
        //        44（wiki 顶栏换成 Luna 柔光玻璃：三层颜色 + SDF 折射 + 双光源 rim，
        //            网页进 layerBackdrop 采样层 + WebView 挂硬件图层防重光栅化）。
        //        45（概览签到卡按"还轮不轮得到你动手"自动收起：QQ / 悦享卡没加凭证、
        //            超核当期打完都隐藏，凭证过期照旧显示；QQ 周签到弹层右上角加
        //            「更多」菜单（打开 Reqable / 打开 QQ游戏中心 / 设定深度链接 Uri）。
        //        46（超核 ret=40004「活动已结束」也进概览的隐藏规则并落盘；修 QQ 那行
        //            和上面小程序签到之间被漏掉的分隔线；深度链接弹窗去掉说明文字、
        //            确定改蓝底白字）。
        //        47（超核「活动已结束」收口到 markEnded：队伍 / holds 这两处被 runCatching
        //            吞掉的 40004 也能当场判出来，立刻收起 + 落盘，直到重新导入凭证）。
        //        48（桌面图标主体字形缩到 80% 留白；关于页 logo 外框 88→108dp、遮罩字形
        //            放大 1.45 倍，扫码胶囊里的应用字形占比同步回到 ~67%）。
        //        49（设置 → 其他：下载条目改成「下载反重力数据面板」，跳转到金山文档汇总页
        //            https://www.kdocs.cn/l/ck97gMP58466 ，副标题「收录 PC 端和 Android 端下载链接」，
        //            去掉蓝奏云提取码复制）。
        // 0.2.5.1（2026-12-18）：50（大都会×灵笼地图 / 掉落；超核 31899 新一期；顶栏渐进模糊
        //            对齐 Miuix 0.9.5 / Luna 1.5.2；弹层标题、错误提示样式与细节文案）。
        //        51（2026-12-23）：云同步（坚果云 WebDAV：每设备快照合并 / 凭证可选 / 对局与详情 /
        //            设置页云同步入口与二级页 / 输入框文字降部裁切修复 / 地图分布提示文案调整）。
        // 0.2.6（2026-12-24）：52（概览页在线时长卡下拉切换「小目标」：角标目标 + 设置弹层，
        //            复用地图分布页猎场官方统计口径；小目标弹层按钮尺寸与底部边距调整）。
        //        53（扫码页左下角两颗按钮改圆角矩形并换成 Miuix glass 材质）。
        //        54（回退扫码按钮材质回半透明黑底 + 淡白描边，保留圆角矩形）。
        versionCode = 54
        versionName = "0.2.6"
    }
    // 发布签名：凭据放 keystore.properties（和 *.jks 一样在 .gitignore 里）。
    // **文件不存在就退化成不签名**，而不是让构建直接失败——别人 clone 下来跑
    // assembleRelease 时不该因为缺密钥而编译不过。
    // 路径相对 rootProject：app/file() 是相对 app 模块的，会找错地方。
    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystoreProps = keystorePropsFile.takeIf { it.exists() }?.let { file ->
        Properties().apply { file.reader(Charsets.UTF_8).use { load(it) } }
    }
    if (keystoreProps == null) {
        logger.warn(
            "未找到 keystore.properties，assembleRelease 将产出**未签名**的 APK，" +
                "不能直接对外发布。",
        )
    }
    signingConfigs {
        keystoreProps?.let { props ->
            create("release") {
                storeFile = rootProject.file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
                // v3 签名默认没开，apksigner 只会验出 v2。打开是为了将来能**轮换密钥**——
                // 想换证书又不让用户卸载重装，v3 的 lineage 是唯一的路。
                //
                // 注意 AGP 的行为：**开了 v3 就会把 v2 关掉**（实测 `enableV2Signing = true`
                // 写了也不生效，产物里只剩 v3 块）。minSdk 33 下这是安全的——
                // v3 从 Android 9 起被支持，而 API < 33 本来就被 minSdk 挡在门外了。
                enableV3Signing = true
            }
        }
    }
    buildTypes {
        release {
            keystoreProps?.let { signingConfig = signingConfigs.getByName("release") }
            // 代码压缩 + 资源收缩。
            // 代码压缩 + 资源收缩。这是把包从 50 多 MB 降下来的唯一量级手段，
            // 不是锦上添花：debug 包里 DEX 占 41 MB（17 个 dex），全是没用到的
            // Compose / Ktor / Room / Coil / Tink 代码，摇树之后只剩真正会被执行到的那部分。
            // 实测 53.29 MB → 11.34 MB。规则都在 proguard-rules.pro 里逐条写了原因。
            isMinifyEnabled = true
            // 地图 / 武器那 491 张图全是 `painterResource(R.drawable.x)` 的静态引用，
            // 收缩是安全的（没有 getIdentifier 这种按名字查的路子，见 MapArt.android.kt 注释）。
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    packaging {
        jniLibs {
            excludes += "lib/*/libandroidx.graphics.path.so"
        }
        resources {
            // OkHttp / Ktor / coroutines 带的许可证声明，运行时读不到
            excludes += "/META-INF/{AL2.0,LGPL2.1,LGPL3}"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "/META-INF/INDEX.LIST"
        }
    }
}

// 只给 release 裁 ABI，产出一个**通用包**（arm64 + arm32 都在，一份 APK 通吃所有真机）。
//
// 为什么不用 `android { splits { abi { ... } } }`：splits 对**所有**变体生效，
// 一旦打开 debug 也只剩 arm 两个 ABI，x86_64 的模拟器直接装不上（实测踩过）。
// 而这里只对 release 精准出手，debug 保持四架构齐全。
//
// 为什么留两个 ARM 而不只留 arm64：省 1 MB 换来"个别 32 位老机装不上"不划算。
// 真要压到极限（每份 10.8 MB、但要发两个文件）时再开 splits。
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.packaging.jniLibs.excludes.addAll(
            listOf(
                "lib/x86/libsqliteJni.so",
                "lib/x86_64/libsqliteJni.so",
                "lib/x86/libgojni.so",
                "lib/x86_64/libgojni.so",
            ),
        )
    }
}
