package com.crowleysimon.weather.status

import android.content.ComponentName
import android.content.Context
import android.content.pm.PermissionInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StatusReadPermissionTest {
    @Test
    fun status_provider_requires_the_signature_permission_and_other_providers_do_not_inherit_it() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PROVIDERS or PackageManager.GET_PERMISSIONS,
        )
        val providers = info.providers?.toList().orEmpty()
        val status = providers.single { it.name == WeatherStatusProvider::class.java.name }
        assertEquals("com.crowleysimon.family.permission.READ_STATUS", status.readPermission)
        assertNull(status.writePermission)
        val declaration = info.permissions!!.single { it.name == status.readPermission }
        assertEquals(PermissionInfo.PROTECTION_SIGNATURE, declaration.protectionLevel and 0xf)
        providers.filter { it.name != status.name }.forEach { assertNull(it.readPermission) }
        assertNotNull(context.packageManager.getProviderInfo(ComponentName(context, WeatherStatusProvider::class.java), 0))
    }
}
