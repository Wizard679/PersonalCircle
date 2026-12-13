package com.personalcircle.offline

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.personalcircle.offline.ui.ComposerActivity
import com.personalcircle.offline.ui.MainActivity
import com.personalcircle.offline.ui.SearchSettingsActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ApplicationSmokeTest {
    @Test
    fun activitiesLaunchAndNetworkIsLimitedToOptionalSync() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val permissions = info.requestedPermissions?.toList().orEmpty()
        assertTrue(permissions.contains(android.Manifest.permission.INTERNET))
        assertTrue(permissions.contains(android.Manifest.permission.ACCESS_NETWORK_STATE))
        assertFalse(permissions.contains(android.Manifest.permission.READ_EXTERNAL_STORAGE))
        assertFalse(permissions.contains(android.Manifest.permission.WRITE_EXTERNAL_STORAGE))
        assertFalse(permissions.contains(android.Manifest.permission.ACCESS_FINE_LOCATION))
        assertFalse(permissions.contains(android.Manifest.permission.CAMERA))

        Robolectric.buildActivity(MainActivity::class.java).setup().get()
        Robolectric.buildActivity(ComposerActivity::class.java).setup().get()
        Robolectric.buildActivity(SearchSettingsActivity::class.java).setup().get()
    }
}
