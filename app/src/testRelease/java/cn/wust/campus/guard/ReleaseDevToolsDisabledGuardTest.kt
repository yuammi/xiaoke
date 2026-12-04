package cn.wust.campus.guard

import cn.wust.campus.devtools.DevTools
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseDevToolsDisabledGuardTest {

    @Test
    fun releaseBuild_physicallyDisablesDeveloperModeAndInterceptors() {
        assertFalse(DevTools.isEnabled)
        assertNull(DevTools.createOkHttpInterceptor())
        assertTrue(DevTools.logs.value.isEmpty())
        assertTrue(DevTools.networkRecords.value.isEmpty())
    }
}
