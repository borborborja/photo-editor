package com.hinnka.mycamera.gallery

import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.app.Application
import android.net.Uri
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class GalleryMediaAccessTest {
    private val context
        get() = RuntimeEnvironment.getApplication()

    @Test
    fun accessFollowsReselectionAndRevocationWithoutRestarting() {
        assertArrayEquals(
            arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED),
            GalleryMediaAccess.permissions(),
        )
        val permissions = shadowOf(context)
        permissions.denyPermissions(*GalleryMediaAccess.permissions())
        assertEquals(GalleryMediaAccess.None, GalleryMediaAccess.current(context))
        permissions.grantPermissions(READ_MEDIA_VISUAL_USER_SELECTED)
        assertEquals(GalleryMediaAccess.Limited, GalleryMediaAccess.current(context))
        permissions.grantPermissions(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
        assertEquals(GalleryMediaAccess.Full, GalleryMediaAccess.current(context))
        permissions.denyPermissions(READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED)
        assertEquals(GalleryMediaAccess.Limited, GalleryMediaAccess.current(context))
        permissions.denyPermissions(READ_MEDIA_IMAGES)
        assertEquals(GalleryMediaAccess.None, GalleryMediaAccess.current(context))
    }

    @Test
    @Config(sdk = [33])
    fun android13RequestsOnlyMediaPermissions() {
        assertArrayEquals(arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO), GalleryMediaAccess.permissions())
        shadowOf(context).grantPermissions(READ_MEDIA_VIDEO)
        assertEquals(GalleryMediaAccess.Limited, GalleryMediaAccess.current(context))
    }

    @Test
    @Config(sdk = [30])
    fun android11UsesOnlyLegacyReadPermission() {
        assertArrayEquals(arrayOf(READ_EXTERNAL_STORAGE), GalleryMediaAccess.permissions())
        shadowOf(context).grantPermissions(READ_EXTERNAL_STORAGE)
        assertEquals(GalleryMediaAccess.Full, GalleryMediaAccess.current(context))
    }

    @Test
    fun selectAllUsesVisibleIdsAndRefreshesMetadataEvenWhenCountsMatchAcrossTabs() {
        fun media(id: String) = MediaData(id, Uri.EMPTY, Uri.EMPTY, id, 100, 200)
        val visible = listOf(media("system-A"), media("system-B"))
        val other = listOf(media("camera-1"), media("camera-2"))
        assertEquals(visible, toggleVisibleSelection(visible, other))
        assertEquals(visible, toggleVisibleSelection(visible, visible.take(1)))
        assertTrue(toggleVisibleSelection(visible, visible.reversed().map { it.copy(dateAdded = 300) }).isEmpty())
    }
}
