package io.github.noctis.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.util.concurrent.ConcurrentHashMap

data class InstalledIconPack(
    val packageName: String,
    val label: String
)

/**
 * Discovers and loads standard ADW / Nova / Lawnchair icon packs (appfilter.xml).
 */
object IconPackManager {
    private const val PREF_NAME = "noctis_ui_prefs"
    private const val KEY_ICON_PACK = "icon_pack_pkg"

    private val ICON_PACK_ACTIONS = listOf(
        "org.adw.launcher.THEMES",
        "com.novalauncher.THEME",
        "com.anddoes.launcher.THEME",
        "com.gau.go.launcherex.theme",
        "com.teslacoilsw.launcher.THEME",
        "com.fede.launcher.THEME_ICONPACK",
        "com.lge.launcher2.THEME"
    )

    private val _selectedPack = MutableStateFlow("")
    val selectedPack: StateFlow<String> = _selectedPack.asStateFlow()

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    @Volatile
    private var initialized = false

    @Volatile
    private var loadedPackPkg: String = ""

    @Volatile
    private var packResources: Resources? = null

    private val componentMap = ConcurrentHashMap<String, String>() // "pkg/activity" -> drawableName
    private val packageMap = ConcurrentHashMap<String, String>()   // "pkg" -> drawableName
    private val componentRegex = Regex("""ComponentInfo\{([^/}]+)/([^}]+)\}""")

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val saved = context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ICON_PACK, "")
            .orEmpty()
        _selectedPack.value = saved
    }

    fun getSelectedPackage(context: Context): String {
        init(context)
        return _selectedPack.value
    }

    fun selectIconPack(context: Context, packPackageName: String) {
        val clean = packPackageName.trim()
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ICON_PACK, clean)
            .apply()
        synchronized(this) {
            loadedPackPkg = ""
            packResources = null
            componentMap.clear()
            packageMap.clear()
        }
        _selectedPack.value = clean
        AppIconCache.clear()
        _version.value = _version.value + 1
    }

    fun listInstalledIconPacks(context: Context): List<InstalledIconPack> {
        val pm = context.packageManager
        val found = linkedMapOf<String, String>()
        for (action in ICON_PACK_ACTIONS) {
            val intent = Intent(action)
            val resolved = runCatching { pm.queryIntentActivities(intent, PackageManager.GET_META_DATA) }
                .getOrDefault(emptyList())
            for (ri in resolved) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || pkg in found) continue
                val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
                found[pkg] = label.ifBlank { pkg }
            }
        }
        return found.entries
            .map { InstalledIconPack(it.key, it.value) }
            .sortedBy { it.label.lowercase() }
    }

    fun loadThemedDrawable(context: Context, targetPackage: String): Drawable? {
        init(context)
        val packPkg = _selectedPack.value
        if (packPkg.isBlank()) return null
        ensurePackLoaded(context, packPkg)
        val res = packResources ?: return null

        // 1. Try exact launch component match first
        val launchComp = runCatching {
            context.packageManager.getLaunchIntentForPackage(targetPackage)?.component
        }.getOrNull()
        val drawableName = if (launchComp != null) {
            componentMap["${launchComp.packageName}/${launchComp.className}"]
                ?: packageMap[targetPackage]
        } else {
            packageMap[targetPackage]
        } ?: return null

        val resId = runCatching { res.getIdentifier(drawableName, "drawable", packPkg) }.getOrDefault(0)
        if (resId == 0) return null
        return runCatching { res.getDrawable(resId, null) }.getOrNull()
    }

    private fun ensurePackLoaded(context: Context, packPkg: String) {
        if (loadedPackPkg == packPkg && packResources != null) return
        synchronized(this) {
            if (loadedPackPkg == packPkg && packResources != null) return
            componentMap.clear()
            packageMap.clear()
            val res = runCatching { context.packageManager.getResourcesForApplication(packPkg) }.getOrNull()
            packResources = res
            loadedPackPkg = packPkg
            if (res == null) return

            // Try res/xml/appfilter first
            val xmlId = runCatching { res.getIdentifier("appfilter", "xml", packPkg) }.getOrDefault(0)
            if (xmlId != 0) {
                runCatching {
                    res.getXml(xmlId).use { parser -> parseAppFilter(parser) }
                }
            }
            // Fallback to assets/appfilter.xml if xml resource was empty
            if (packageMap.isEmpty()) {
                runCatching {
                    res.assets.open("appfilter.xml").use { input ->
                        val factory = XmlPullParserFactory.newInstance()
                        val parser = factory.newPullParser()
                        parser.setInput(input, "UTF-8")
                        parseAppFilter(parser)
                    }
                }
            }
        }
    }

    private fun parseAppFilter(parser: XmlPullParser) {
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "item") {
                val comp = parser.getAttributeValue(null, "component")
                val drawable = parser.getAttributeValue(null, "drawable")
                if (!comp.isNullOrBlank() && !drawable.isNullOrBlank()) {
                    val m = componentRegex.find(comp)
                    if (m != null) {
                        val pkg = m.groupValues[1]
                        val cls = m.groupValues[2]
                        componentMap["$pkg/$cls"] = drawable
                        packageMap.putIfAbsent(pkg, drawable)
                    }
                }
            }
            event = parser.next()
        }
    }
}
