package org.fuelstat.core

import org.fuelstat.core.AppVersionCheck.Status
import org.fuelstat.core.api.AppVersions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppVersionCheckTest {
    @Test
    fun `versions compare numerically`() {
        assertEquals(-1, AppVersionCheck.compare("0.2.0", "0.10.0"))
        assertEquals(1, AppVersionCheck.compare("1.0.0", "0.99.99"))
        assertEquals(0, AppVersionCheck.compare("0.2.0", "0.2.0"))
        listOf("0.2", "0.2.0-beta", "a.b.c", "0.-1.0", "").forEach { assertNull(AppVersionCheck.compare(it, "0.2.0"), it) }
    }

    @Test
    fun `status follows minimum and recommended version`() {
        val versions = AppVersions("0.2.0", "0.3.0")
        assertEquals(Status.UpdateRequired("0.2.0"), AppVersionCheck.status("0.1.0", versions))
        assertEquals(Status.UpdateRecommended("0.3.0"), AppVersionCheck.status("0.2.0", versions))
        assertEquals(Status.UpToDate, AppVersionCheck.status("0.3.0", versions))
        assertEquals(Status.UpToDate, AppVersionCheck.status("dev", versions))
        assertEquals(Status.UpToDate, AppVersionCheck.status("0.1.0", AppVersions()))
        assertEquals(Status.UpToDate, AppVersionCheck.status("0.1.0", null))
    }
}
