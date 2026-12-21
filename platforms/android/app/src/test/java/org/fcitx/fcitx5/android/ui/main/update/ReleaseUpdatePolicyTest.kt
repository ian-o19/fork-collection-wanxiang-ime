package org.fcitx.fcitx5.android.ui.main.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseUpdatePolicyTest {
    private fun release(marker: String? = "v0.1.23", tag: String = "v0.1.24") =
        ReleaseInfo(tag, tag, marker?.let {
            "<!-- wanxiang-ime-android-last-changed: $it -->"
        }.orEmpty(), emptyList())

    @Test fun windowsOnlyReleaseDoesNotNotifyCurrentAndroid() {
        assertFalse(UpdateRepository.isAndroidUpdateAvailable(release(), "0.1.23"))
        assertFalse(UpdateRepository.isAndroidUpdateAvailable(release(), "0.1.24"))
        assertTrue(UpdateRepository.isAndroidUpdateAvailable(release(), "0.1.22"))
    }

    @Test fun majorOrMinorMilestonesAreComparedNumerically() {
        assertTrue(UpdateRepository.isAndroidUpdateAvailable(release("v0.2.0", "v0.2.0"), "0.1.999"))
        assertFalse(UpdateRepository.isAndroidUpdateAvailable(release("v0.2.0", "v1.0.0"), "0.2.0"))
    }

    @Test fun missingOrInvalidMetadataFallsBackToReleaseTag() {
        assertTrue(UpdateRepository.isAndroidUpdateAvailable(release(null), "0.1.23"))
        assertTrue(UpdateRepository.isAndroidUpdateAvailable(release("v0.1.25"), "0.1.23"))
        val duplicate = release().let { it.copy(releaseBody = it.releaseBody + "\n" + it.releaseBody) }
        assertTrue(UpdateRepository.isAndroidUpdateAvailable(duplicate, "0.1.23"))
    }
}
