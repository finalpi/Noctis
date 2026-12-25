package io.github.noctis.model

/**
 * Identifies an Android package scoped to a specific Android user (e.g., 0 = primary, 999 = DualApps).
 */
data class UserPkg(
    val userId: Int,
    val packageName: String
) : Comparable<UserPkg> {

    fun toKey(): String = "$userId:$packageName"

    override fun compareTo(other: UserPkg): Int {
        val pkgCmp = packageName.compareTo(other.packageName)
        return if (pkgCmp != 0) pkgCmp else userId.compareTo(other.userId)
    }

    companion object {
        fun parse(raw: String): UserPkg? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val idx = trimmed.indexOf(':')
            return if (idx > 0) {
                val uid = trimmed.substring(0, idx).toIntOrNull() ?: return null
                val pkg = trimmed.substring(idx + 1).trim()
                if (pkg.isEmpty()) null else UserPkg(uid, pkg)
            } else {
                UserPkg(0, trimmed)
            }
        }
    }
}
