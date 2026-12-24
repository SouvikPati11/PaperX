package com.paperx.pdfeditor

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches PaperX branding`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("PaperX", context.getString(R.string.app_name))
    }

    @Test
    fun `manifest declares zero internet or broad storage permissions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val perms = pkgInfo.requestedPermissions?.toSet() ?: emptySet()
        assertFalse("INTERNET must not be declared", perms.contains("android.permission.INTERNET"))
        assertFalse("READ_EXTERNAL_STORAGE must not be declared", perms.contains("android.permission.READ_EXTERNAL_STORAGE"))
        assertFalse("WRITE_EXTERNAL_STORAGE must not be declared", perms.contains("android.permission.WRITE_EXTERNAL_STORAGE"))
        assertFalse("READ_MEDIA_IMAGES must not be declared", perms.contains("android.permission.READ_MEDIA_IMAGES"))
    }
}
