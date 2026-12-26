package io.github.noctis

import io.github.noctis.config.ConfigCodec
import io.github.noctis.model.NoctisConfig
import io.github.noctis.model.UserPkg
import io.github.noctis.model.VirtualGalleryPolicy
import io.github.noctis.model.VirtualGalleryTempItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualGalleryPolicyTest {

    @Test
    fun globalAndTargetIsolationModesRespectExemptionsAndWhitelist() {
        val wechat = UserPkg(0, "com.tencent.mm")
        val xhs = UserPkg(0, "com.xingin.xhs")
        val cfgGlobal = NoctisConfig(
            virtualGalleryEnabled = true,
            virtualGalleryGlobalMode = true,
            virtualGalleryWhitelistPkgs = setOf(xhs)
        )

        // Regular 3rd-party app isolated
        assertTrue(VirtualGalleryPolicy.shouldIsolateCaller(cfgGlobal, 10200, wechat.packageName, isSystemApp = false))
        // Whitelisted app exempt
        assertFalse(VirtualGalleryPolicy.shouldIsolateCaller(cfgGlobal, 10201, xhs.packageName, isSystemApp = false))
        // Built-in gallery/camera/system exempt
        assertFalse(VirtualGalleryPolicy.shouldIsolateCaller(cfgGlobal, 10100, "com.google.android.apps.photos", isSystemApp = false))
        assertFalse(VirtualGalleryPolicy.shouldIsolateCaller(cfgGlobal, 10101, "com.vendor.system.app", isSystemApp = true))
        assertFalse(VirtualGalleryPolicy.shouldIsolateCaller(cfgGlobal, 1000, "android", isSystemApp = true))

        // App-list mode only isolates explicitly selected apps
        val cfgList = cfgGlobal.copy(
            virtualGalleryGlobalMode = false,
            virtualGalleryTargetPkgs = setOf(wechat)
        )
        assertTrue(VirtualGalleryPolicy.shouldIsolateCaller(cfgList, 10200, wechat.packageName, isSystemApp = false))
        assertFalse(VirtualGalleryPolicy.shouldIsolateCaller(cfgList, 10201, xhs.packageName, isSystemApp = false))
    }

    @Test
    fun sqlFilterIncludesAllowedFoldersActiveTempItemsAndPreservesNonPhotoFiles() {
        val now = 1_700_000_000_000L
        val activePhoto = VirtualGalleryTempItem(
            mediaId = 4242L,
            path = "/storage/emulated/0/DCIM/Camera/IMG_001.jpg",
            displayName = "IMG_001.jpg",
            addedAtMs = now - 10_000L,
            expiresAtMs = now + 600_000L
        )
        val expiredPhoto = VirtualGalleryTempItem(
            mediaId = 9999L,
            path = "/storage/emulated/0/DCIM/Camera/OLD.jpg",
            displayName = "OLD.jpg",
            addedAtMs = now - 600_000L,
            expiresAtMs = now - 1000L
        )
        val cfg = NoctisConfig(
            virtualGalleryEnabled = true,
            virtualGalleryAllowSelfOwned = true,
            virtualGalleryAllowedFolders = setOf("Pictures/Screenshots"),
            virtualGalleryTempItems = listOf(activePhoto, expiredPhoto)
        )

        val imgFilter = VirtualGalleryPolicy.buildSqlFilter(
            cfg,
            callingPkg = "com.tencent.mm",
            uriKind = VirtualGalleryPolicy.MediaUriKind.IMAGES_OR_VIDEO,
            nowMs = now
        )
        assertTrue(imgFilter.selection.contains("relative_path LIKE ?"))
        assertTrue(imgFilter.selectionArgs.contains("Pictures/Screenshots/%"))
        assertTrue(imgFilter.selectionArgs.contains("4242"))
        assertFalse(imgFilter.selectionArgs.contains("9999"))
        assertTrue(imgFilter.selectionArgs.contains("com.tencent.mm"))

        // Files table must not hide PDFs / documents (media_type != 1 AND media_type != 3)
        val filesFilter = VirtualGalleryPolicy.buildSqlFilter(
            cfg,
            callingPkg = "com.tencent.mm",
            uriKind = VirtualGalleryPolicy.MediaUriKind.FILES_TABLE,
            nowMs = now
        )
        assertTrue(filesFilter.selection.startsWith("(media_type != 1 AND media_type != 3) OR ("))

        // Strict-safe fallback omits _data and owner_package_name; empty filter uses strict-grammar _id = ?
        val strictFilter = VirtualGalleryPolicy.buildSqlFilter(
            cfg,
            callingPkg = "com.tencent.mm",
            uriKind = VirtualGalleryPolicy.MediaUriKind.IMAGES_OR_VIDEO,
            nowMs = now,
            strictSafeOnly = true
        )
        assertFalse(strictFilter.selection.contains("_data"))
        assertFalse(strictFilter.selection.contains("owner_package_name"))
        assertTrue(strictFilter.selection.contains("relative_path LIKE ?"))
        assertTrue(strictFilter.selectionArgs.contains("4242"))

        val emptyFilter = VirtualGalleryPolicy.buildSqlFilter(
            NoctisConfig(
                virtualGalleryEnabled = true,
                virtualGalleryAllowSelfOwned = false,
                virtualGalleryAllowedFolders = emptySet(),
                virtualGalleryTempItems = emptyList()
            ),
            callingPkg = "com.tencent.mm",
            uriKind = VirtualGalleryPolicy.MediaUriKind.IMAGES_OR_VIDEO,
            nowMs = now
        )
        assertEquals("_id = ?", emptyFilter.selection)
        assertEquals(listOf("-1"), emptyFilter.selectionArgs)

        // Merge with existing query selection
        val (mergedSel, mergedArgs) = VirtualGalleryPolicy.mergeSelection(
            existingSelection = "mime_type = ?",
            existingArgs = arrayOf("image/jpeg"),
            filter = imgFilter
        )
        assertTrue(mergedSel.startsWith("(mime_type = ?) AND ("))
        assertEquals("image/jpeg", mergedArgs[0])
        assertEquals(1 + imgFilter.selectionArgs.size, mergedArgs.size)

        // URI classification skips picker and audio, supports user-scoped @media authorities
        assertEquals(
            VirtualGalleryPolicy.MediaUriKind.IMAGES_OR_VIDEO,
            VirtualGalleryPolicy.classifyMediaUri("content://media/external/images/media")
        )
        assertEquals(
            VirtualGalleryPolicy.MediaUriKind.IMAGES_OR_VIDEO,
            VirtualGalleryPolicy.classifyMediaUri("content://0@media/external/images/media")
        )
        assertEquals(
            VirtualGalleryPolicy.MediaUriKind.FILES_TABLE,
            VirtualGalleryPolicy.classifyMediaUri("content://999@media/external_primary/files")
        )
        assertEquals(
            VirtualGalleryPolicy.MediaUriKind.IGNORE,
            VirtualGalleryPolicy.classifyMediaUri("content://media/picker/0/com.android.providers.media.photopicker/media/123")
        )
        assertEquals(
            VirtualGalleryPolicy.MediaUriKind.IGNORE,
            VirtualGalleryPolicy.classifyMediaUri("content://media/external/audio/media")
        )

        // Standalone WHERE clause for SQLiteQueryBuilder.appendWhereStandalone
        val standalone = VirtualGalleryPolicy.buildStandaloneWhereClause(
            config = cfg,
            callingPkg = "com.tencent.mm",
            uriKind = VirtualGalleryPolicy.MediaUriKind.IMAGES_OR_VIDEO,
            nowMs = now
        )
        assertTrue(standalone.contains("relative_path = 'Pictures/Screenshots/'"))
        assertTrue(standalone.contains("_id IN (4242)"))
        assertTrue(standalone.contains("_display_name = 'IMG_001.jpg'"))
        assertTrue(standalone.contains("owner_package_name = 'com.tencent.mm'"))
        assertFalse(standalone.contains("9999"))

        // JOIN table prefix prevents ambiguous column name errors
        assertEquals("", VirtualGalleryPolicy.extractPrimaryTablePrefix("images"))
        assertEquals("files.", VirtualGalleryPolicy.extractPrimaryTablePrefix("files LEFT OUTER JOIN local_metadata ON files._id = local_metadata._id"))
        val joinedClause = VirtualGalleryPolicy.buildStandaloneWhereClause(
            config = cfg,
            callingPkg = "com.tencent.mm",
            uriKind = VirtualGalleryPolicy.MediaUriKind.FILES_TABLE,
            nowMs = now,
            tablePrefix = "files."
        )
        assertTrue(joinedClause.contains("files.media_type != 1"))
        assertTrue(joinedClause.contains("files._id IN (4242)"))

        // Default allowed folders include Pictures/NoctisShare dedicated album
        assertTrue(VirtualGalleryPolicy.VIRTUAL_ALBUM_FOLDER in VirtualGalleryPolicy.DEFAULT_ALLOWED_FOLDERS)
        assertFalse(VirtualGalleryPolicy.isRestrictedMediaAlbumForFuse(NoctisConfig(virtualGalleryEnabled = true), "/storage/emulated/0/Pictures/NoctisShare"))

        // FUSE album restriction allows Pictures/Screenshots and Android/data, blocks DCIM/Camera except active temp files
        assertFalse(VirtualGalleryPolicy.isRestrictedMediaAlbumForFuse(cfg, "/storage/emulated/0/Pictures/Screenshots"))
        assertFalse(VirtualGalleryPolicy.isRestrictedMediaAlbumForFuse(cfg, "/storage/emulated/0/Pictures"))
        assertFalse(VirtualGalleryPolicy.isRestrictedMediaAlbumForFuse(cfg, "/storage/emulated/0/Android/data/com.tencent.mm"))
        assertTrue(VirtualGalleryPolicy.isRestrictedMediaAlbumForFuse(cfg, "/storage/emulated/0/DCIM/Camera"))
        assertEquals(
            listOf("IMG_001.jpg"),
            VirtualGalleryPolicy.tempFilenamesInFolder(cfg, "com.tencent.mm", "/storage/emulated/0/DCIM/Camera", nowMs = now)
        )
    }

    @Test
    fun configCodecRoundTripsVirtualGalleryConfig() {
        val original = NoctisConfig(
            virtualGalleryEnabled = true,
            virtualGalleryGlobalMode = false,
            virtualGalleryAllowSelfOwned = false,
            virtualGalleryAllowedFolders = setOf("Pictures/Screenshots", "DCIM/Share"),
            virtualGalleryWhitelistPkgs = setOf(UserPkg(0, "com.example.trusted")),
            virtualGalleryTargetPkgs = setOf(UserPkg(0, "com.tencent.mm"), UserPkg(999, "com.tencent.mm")),
            virtualGalleryTempItems = listOf(
                VirtualGalleryTempItem(101L, "/storage/emulated/0/DCIM/Camera/a.jpg", "a.jpg", 1000L, 5000L, "")
            )
        )
        val decoded = ConfigCodec.decodeConfig(ConfigCodec.encodeConfig(original))
        assertEquals(original.virtualGalleryEnabled, decoded.virtualGalleryEnabled)
        assertEquals(original.virtualGalleryGlobalMode, decoded.virtualGalleryGlobalMode)
        assertEquals(original.virtualGalleryAllowSelfOwned, decoded.virtualGalleryAllowSelfOwned)
        assertEquals(original.virtualGalleryAllowedFolders, decoded.virtualGalleryAllowedFolders)
        assertEquals(original.virtualGalleryWhitelistPkgs, decoded.virtualGalleryWhitelistPkgs)
        assertEquals(original.virtualGalleryTargetPkgs, decoded.virtualGalleryTargetPkgs)
        assertEquals(original.virtualGalleryTempItems, decoded.virtualGalleryTempItems)
    }
}
