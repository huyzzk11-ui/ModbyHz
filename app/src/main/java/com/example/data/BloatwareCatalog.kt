package com.example.data

object BloatwareCatalog {

    val entries: List<BloatwareEntry> = listOf(
        // Samsung
        BloatwareEntry(
            packageName = "com.samsung.android.bixby.agent",
            label = "Bixby Voice",
            vendor = "Samsung",
            risk = BloatRisk.SAFE,
            description = "Samsung Bixby voice assistant"
        ),
        BloatwareEntry(
            packageName = "com.samsung.android.app.spage",
            label = "Samsung Free / Daily",
            vendor = "Samsung",
            risk = BloatRisk.SAFE,
            description = "Home screen feed aggregator"
        ),
        BloatwareEntry(
            packageName = "com.samsung.android.game.gos",
            label = "Game Optimizing Service",
            vendor = "Samsung",
            risk = BloatRisk.CAUTION,
            description = "Samsung thermal throttling service; disabling may affect Game Launcher"
        ),
        BloatwareEntry(
            packageName = "com.samsung.android.arzone",
            label = "AR Zone",
            vendor = "Samsung",
            risk = BloatRisk.SAFE,
            description = "AR stickers and emoji studio"
        ),
        BloatwareEntry(
            packageName = "com.samsung.android.aremoji",
            label = "AR Emoji",
            vendor = "Samsung",
            risk = BloatRisk.SAFE,
            description = "AR avatar camera add-on"
        ),

        // Xiaomi / MIUI / HyperOS
        BloatwareEntry(
            packageName = "com.miui.msa.global",
            label = "MSA (MIUI System Ads)",
            vendor = "Xiaomi",
            risk = BloatRisk.SAFE,
            description = "MIUI ad delivery daemon"
        ),
        BloatwareEntry(
            packageName = "com.miui.analytics",
            label = "MIUI Analytics",
            vendor = "Xiaomi",
            risk = BloatRisk.SAFE,
            description = "Xiaomi background telemetry reporter"
        ),
        BloatwareEntry(
            packageName = "com.miui.daemon",
            label = "MIUI Daemon",
            vendor = "Xiaomi",
            risk = BloatRisk.CAUTION,
            description = "System diagnostics daemon; safe on most MIUI/HyperOS builds"
        ),
        BloatwareEntry(
            packageName = "com.xiaomi.mipicks",
            label = "GetApps",
            vendor = "Xiaomi",
            risk = BloatRisk.SAFE,
            description = "Xiaomi alternate app store"
        ),
        BloatwareEntry(
            packageName = "com.miui.yellowpage",
            label = "Yellow Pages",
            vendor = "Xiaomi",
            risk = BloatRisk.SAFE,
            description = "Caller ID directory integration"
        ),

        // Oppo / Realme
        BloatwareEntry(
            packageName = "com.heytap.browser",
            label = "HeyTap Browser",
            vendor = "Oppo",
            risk = BloatRisk.SAFE,
            description = "ColorOS preinstalled browser"
        ),
        BloatwareEntry(
            packageName = "com.heytap.market",
            label = "App Market",
            vendor = "Oppo",
            risk = BloatRisk.SAFE,
            description = "Oppo/Realme secondary app store"
        ),
        BloatwareEntry(
            packageName = "com.coloros.gamespace",
            label = "Game Space",
            vendor = "Oppo",
            risk = BloatRisk.CAUTION,
            description = "ColorOS game overlay; remove only if using System Control Game Booster"
        ),
        BloatwareEntry(
            packageName = "com.oplus.crashbox",
            label = "Oplus CrashBox",
            vendor = "Oppo",
            risk = BloatRisk.SAFE,
            description = "Background crash log uploader"
        ),

        // Vivo / iQOO
        BloatwareEntry(
            packageName = "com.vivo.browser",
            label = "Vivo Browser",
            vendor = "Vivo",
            risk = BloatRisk.SAFE,
            description = "FuntouchOS stock browser"
        ),
        BloatwareEntry(
            packageName = "com.vivo.appstore",
            label = "V-Appstore",
            vendor = "Vivo",
            risk = BloatRisk.SAFE,
            description = "Vivo preinstalled app marketplace"
        ),
        BloatwareEntry(
            packageName = "com.vivo.hiboard",
            label = "Jovi / HiBoard",
            vendor = "Vivo",
            risk = BloatRisk.SAFE,
            description = "Launcher smart feed assistant"
        ),

        // Google & Preloaded Partner Bloat
        BloatwareEntry(
            packageName = "com.facebook.system",
            label = "Meta App Installer",
            vendor = "Partner / Preload",
            risk = BloatRisk.SAFE,
            description = "Background Facebook/Meta installer stub"
        ),
        BloatwareEntry(
            packageName = "com.facebook.appmanager",
            label = "Meta App Manager",
            vendor = "Partner / Preload",
            risk = BloatRisk.SAFE,
            description = "Background Facebook/Meta updater"
        ),
        BloatwareEntry(
            packageName = "com.facebook.services",
            label = "Meta Services",
            vendor = "Partner / Preload",
            risk = BloatRisk.SAFE,
            description = "Background Facebook/Meta companion service"
        ),
        BloatwareEntry(
            packageName = "com.google.android.apps.tachyon",
            label = "Google Meet (Legacy Duo)",
            vendor = "Google",
            risk = BloatRisk.SAFE,
            description = "Preloaded video calling client"
        ),
        BloatwareEntry(
            packageName = "com.google.android.videos",
            label = "Google TV",
            vendor = "Google",
            risk = BloatRisk.SAFE,
            description = "Preloaded media storefront"
        ),
        BloatwareEntry(
            packageName = "com.google.android.feedback",
            label = "Market Feedback Agent",
            vendor = "Google",
            risk = BloatRisk.CAUTION,
            description = "Crash feedback reporter for Play Store"
        )
    )
}
