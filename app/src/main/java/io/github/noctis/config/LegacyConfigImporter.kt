package io.github.noctis.config

import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.UserPkg
import io.github.noctis.root.RootShell

data class LegacyImportResult(
    val sourceDir: String,
    val detectedUsers: List<Int>,
    val smartFreezePkgs: Set<UserPkg>,
    val enableOnLaunchPkgs: Set<UserPkg>,
    val bgRestrictPkgs: Set<UserPkg>,
    val residentPkgs: Set<UserPkg>,
    val remindingOpCodes: Set<Int> = emptySet(),
    val bgRestrictEnabled: Boolean,
    val smartFreezeScreenOffEnabled: Boolean
) {
    fun mergeInto(base: NoctisConfig): NoctisConfig = base.copy(
        smartFreezeScreenOffEnabled = smartFreezeScreenOffEnabled,
        bgRestrictScreenOffEnabled = bgRestrictEnabled,
        enableOnLaunchEnabled = enableOnLaunchPkgs.isNotEmpty() || smartFreezePkgs.isNotEmpty(),
        smartFreezePkgs = base.smartFreezePkgs + smartFreezePkgs,
        enableOnLaunchPkgs = base.enableOnLaunchPkgs + enableOnLaunchPkgs,
        bgRestrictPkgs = base.bgRestrictPkgs + bgRestrictPkgs,
        residentPkgs = base.residentPkgs + residentPkgs,
        opsReminderCodes = if (remindingOpCodes.isNotEmpty()) base.opsReminderCodes + remindingOpCodes else base.opsReminderCodes,
        updatedAtMs = System.currentTimeMillis()
    )
}

/**
 * Read-only migration importer for legacy XML-based system manager configurations.
 * Pure XML parsers are kept public for JVM unit tests.
 */
object LegacyConfigImporter {

    private const val LEGACY_DATA_GLOB = "/data/system/thanos_*"
    private const val LEGACY_SETTINGS_XML = "thanos.xml"

    private val STRING_TAG_REGEX = Regex("<string>([^<]+)</string>")
    private val SETTING_TAG_REGEX = Regex("name=\"([^\"]+)\"[^>]*value=\"([^\"]+)\"")

    fun parseXmlStringSet(xml: String?): Set<String> {
        if (xml.isNullOrBlank()) return emptySet()
        return STRING_TAG_REGEX.findAll(xml)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .toCollection(linkedSetOf())
    }

    fun parseLegacySettings(xml: String?): Map<String, String> {
        if (xml.isNullOrBlank()) return emptyMap()
        val map = linkedMapOf<String, String>()
        SETTING_TAG_REGEX.findAll(xml).forEach { m ->
            map[m.groupValues[1]] = m.groupValues[2]
        }
        return map
    }

    fun scanFromDevice(): LegacyImportResult? {
        val script = """
            LDIR=${'$'}(ls -d $LEGACY_DATA_GLOB 2>/dev/null | head -n 1)
            if [ -z "${'$'}LDIR" ]; then exit 2; fi
            echo "===DIR:${'$'}LDIR==="
            for UDIR in "${'$'}LDIR"/data/u/*; do
              [ -d "${'$'}UDIR" ] || continue
              UID_NUM=${'$'}(basename "${'$'}UDIR")
              case "${'$'}UID_NUM" in
                *[!0-9]*|"") continue ;;
              esac
              echo "===USER:${'$'}UID_NUM==="
              for F in $LEGACY_SETTINGS_XML smart_freeze_pkgs.xml enable_on_launch_pkgs.xml bg_restrict_pkgs.xml resident_pkgs.xml reminding_ops.xml; do
                if [ -f "${'$'}UDIR/${'$'}F" ]; then
                  echo "===FILE:${'$'}UID_NUM:${'$'}F==="
                  cat "${'$'}UDIR/${'$'}F"
                  echo ""
                fi
              done
            done
        """.trimIndent()

        val res = RootShell.exec(script, timeoutSeconds = 12)
        if (!res.isSuccess || res.stdout.isBlank()) return null

        var sourceDir = ""
        val users = linkedSetOf<Int>()
        val fileContents = linkedMapOf<Pair<Int, String>, StringBuilder>()
        var currentKey: Pair<Int, String>? = null

        for (line in res.stdout.lineSequence()) {
            when {
                line.startsWith("===DIR:") && line.endsWith("===") -> {
                    sourceDir = line.removePrefix("===DIR:").removeSuffix("===")
                    currentKey = null
                }
                line.startsWith("===USER:") && line.endsWith("===") -> {
                    line.removePrefix("===USER:").removeSuffix("===").toIntOrNull()?.let { users += it }
                    currentKey = null
                }
                line.startsWith("===FILE:") && line.endsWith("===") -> {
                    val body = line.removePrefix("===FILE:").removeSuffix("===")
                    val parts = body.split(':', limit = 2)
                    val uid = parts.getOrNull(0)?.toIntOrNull()
                    val name = parts.getOrNull(1)
                    currentKey = if (uid != null && name != null) {
                        val k = uid to name
                        fileContents.getOrPut(k) { StringBuilder() }
                        k
                    } else null
                }
                else -> {
                    currentKey?.let { fileContents[it]?.append(line)?.append('\n') }
                }
            }
        }

        if (sourceDir.isEmpty()) return null

        return buildImportResult(sourceDir, users.sorted(), fileContents.mapValues { it.value.toString() })
    }

    /** Pure JVM-safe scan over local filesystem (works directly inside system_server as UID 1000 without Root). */
    fun scanDirectFromFilesystem(systemRootDir: java.io.File = java.io.File("/data/system")): LegacyImportResult? {
        val dirs = systemRootDir.listFiles { f -> f.isDirectory && f.name.startsWith("thanos_") }
            ?.sortedBy { it.name }
            ?: return null
        val source = dirs.firstOrNull() ?: return null
        val uRoot = java.io.File(source, "data/u")
        if (!uRoot.isDirectory) return null
        val targetFiles = listOf(
            LEGACY_SETTINGS_XML,
            "smart_freeze_pkgs.xml",
            "enable_on_launch_pkgs.xml",
            "bg_restrict_pkgs.xml",
            "resident_pkgs.xml",
            "reminding_ops.xml"
        )
        val users = linkedSetOf<Int>()
        val fileContents = linkedMapOf<Pair<Int, String>, String>()
        uRoot.listFiles()?.forEach { uDir ->
            val uid = uDir.name.toIntOrNull() ?: return@forEach
            if (uid < 0 || !uDir.isDirectory) return@forEach
            users += uid
            for (name in targetFiles) {
                val f = java.io.File(uDir, name)
                if (f.isFile && f.canRead()) {
                    runCatching { f.readText(Charsets.UTF_8) }.getOrNull()?.let { text ->
                        fileContents[uid to name] = text
                    }
                }
            }
        }
        return buildImportResult(source.absolutePath, users.sorted(), fileContents)
    }

    fun buildImportResult(
        sourceDir: String,
        detectedUsers: List<Int>,
        fileContents: Map<Pair<Int, String>, String>
    ): LegacyImportResult {
        val smartFreeze = linkedSetOf<UserPkg>()
        val enableOnLaunch = linkedSetOf<UserPkg>()
        val bgRestrict = linkedSetOf<UserPkg>()
        val resident = linkedSetOf<UserPkg>()
        val remindingOps = linkedSetOf<Int>()
        var bgEnabled = true
        var sfScreenOff = true

        for ((key, text) in fileContents) {
            val (uid, fileName) = key
            when (fileName) {
                LEGACY_SETTINGS_XML -> if (uid == 0) {
                    val settings = parseLegacySettings(text)
                    bgEnabled = settings["PREF_BG_RESTRICT_ENABLED"]?.equals("true", ignoreCase = true) ?: true
                    sfScreenOff = settings["PREF_SMART_FREEZE_SCREEN_OFF_CHECK_ENABLED"]?.equals("true", ignoreCase = true) ?: true
                }
                "smart_freeze_pkgs.xml" -> parseXmlStringSet(text).forEach { smartFreeze += UserPkg(uid, it) }
                "enable_on_launch_pkgs.xml" -> parseXmlStringSet(text).forEach { enableOnLaunch += UserPkg(uid, it) }
                "bg_restrict_pkgs.xml" -> parseXmlStringSet(text).forEach { bgRestrict += UserPkg(uid, it) }
                "resident_pkgs.xml" -> parseXmlStringSet(text).forEach { resident += UserPkg(uid, it) }
                "reminding_ops.xml" -> parseXmlStringSet(text).mapNotNull { it.toIntOrNull() }.filter { it in 0..120 }.forEach { remindingOps += it }
            }
        }

        return LegacyImportResult(
            sourceDir = sourceDir,
            detectedUsers = detectedUsers,
            smartFreezePkgs = smartFreeze,
            enableOnLaunchPkgs = enableOnLaunch,
            bgRestrictPkgs = bgRestrict,
            residentPkgs = resident,
            remindingOpCodes = remindingOps,
            bgRestrictEnabled = bgEnabled,
            smartFreezeScreenOffEnabled = sfScreenOff
        )
    }
}
