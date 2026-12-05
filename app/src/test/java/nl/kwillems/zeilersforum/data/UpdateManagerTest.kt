package nl.kwillems.zeilersforum.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManagerTest {
    @Test fun versionCompare() {
        assertTrue(UpdateManager.isNewer("3.2.4", "3.2.3"))
        assertTrue(UpdateManager.isNewer("3.2.10", "3.2.9"))
        assertTrue(UpdateManager.isNewer("v3.3.0", "3.2.9"))
        assertTrue(UpdateManager.isNewer("4.0", "3.9.9"))
        assertFalse(UpdateManager.isNewer("3.2.3", "3.2.3"))
        assertFalse(UpdateManager.isNewer("3.2.3", "3.2.3-debug"))
        assertFalse(UpdateManager.isNewer("3.2.2", "3.2.3"))
    }

    @Test fun profileForAndroidVersion() {
        val names = listOf("zeilersforum_v3.0.14.apk", "zeilersforum_v3.0.14_api28.dm", "zeilersforum_v3.0.14_api31.dm")
        assertEquals("zeilersforum_v3.0.14_api31.dm", UpdateManager.pickProfile(names, 36))
        assertEquals("zeilersforum_v3.0.14_api31.dm", UpdateManager.pickProfile(names, 31))
        assertEquals("zeilersforum_v3.0.14_api28.dm", UpdateManager.pickProfile(names, 30))
        assertNull(UpdateManager.pickProfile(names, 27))
        // Release zonder profielen (zoals tot en met 3.0.13): gewoon zonder.
        assertNull(UpdateManager.pickProfile(listOf("zeilersforum_v3.0.13.apk"), 36))
        // Alleen het nieuwe formaat: niet gebruiken op Android 9-11.
        assertNull(UpdateManager.pickProfile(listOf("x_api31.dm"), 30))
    }

    @Test fun playStoreMarker() {
        assertTrue(UpdateManager.isPlayStoreRelease("[playstore]\nDe app staat nu in de Play Store."))
        assertTrue(UpdateManager.isPlayStoreRelease("Verhuisd. [PlayStore]"))
        assertFalse(UpdateManager.isPlayStoreRelease("Gewone release met verbeteringen"))
        assertFalse(UpdateManager.isPlayStoreRelease(null))
        assertEquals("De app staat nu in de Play Store.", UpdateManager.withoutMarker("[playstore]\nDe app staat nu in de Play Store."))
    }
}
