package com.personalcircle.offline

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.personalcircle.offline.ui.ComposerActivity
import com.personalcircle.offline.ui.MainActivity
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ApplicationSmokeTest {
    @Test
    fun mainAndComposerLaunchWithoutInternetPermission() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertFalse(info.requestedPermissions?.contains(android.Manifest.permission.INTERNET) == true)

        Robolectric.buildActivity(MainActivity::class.java).setup().get()
        Robolectric.buildActivity(ComposerActivity::class.java).setup().get()
    }
}
