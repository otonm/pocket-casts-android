package au.com.shiftyjelly.pocketcasts.utils.featureflag

import app.cash.turbine.test
import au.com.shiftyjelly.pocketcasts.sharedtest.InMemoryFeatureFlagRule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FeatureFlagTest {
    @get:Rule
    val featureFlagRule = InMemoryFeatureFlagRule()

    @Test
    fun `read feature flag value`() {
        val isEnabled = FeatureFlag.isEnabled(Feature.TEST_FREE_FEATURE)

        assertTrue(isEnabled)
    }

    @Test
    fun `modify feature flag value`() {
        FeatureFlag.setEnabled(Feature.TEST_FREE_FEATURE, false)

        val isEnabled = FeatureFlag.isEnabled(Feature.TEST_FREE_FEATURE)

        assertFalse(isEnabled)
    }

    @Test
    fun `use default feature flag value when there are no providers installed`() {
        FeatureFlag.clearProviders()
        FeatureFlag.setEnabled(Feature.TEST_FREE_FEATURE, false)

        val isEnabled = FeatureFlag.isEnabled(Feature.TEST_FREE_FEATURE)

        assertTrue(isEnabled)
    }

    @Test
    fun `feature flag values are updated`() = runTest {
        FeatureFlag.isEnabledFlow(Feature.TEST_FREE_FEATURE).test {
            assertTrue(awaitItem())

            FeatureFlag.setEnabled(Feature.TEST_FREE_FEATURE, false)
            assertFalse(awaitItem())

            FeatureFlag.setEnabled(Feature.TEST_FREE_FEATURE, true)
            assertTrue(awaitItem())
        }
    }

    @Test
    fun `feature flag flow is cached`() {
        val flow1 = FeatureFlag.isEnabledFlow(Feature.TEST_FREE_FEATURE)
        val flow2 = FeatureFlag.isEnabledFlow(Feature.TEST_FREE_FEATURE)

        assertEquals(flow1, flow2)
    }

    @Test
    fun `immutable value doesn't change`() {
        FeatureFlag.setEnabled(Feature.TEST_FREE_FEATURE, false)
        assertFalse(FeatureFlag.isEnabled(Feature.TEST_FREE_FEATURE, immutable = true))

        FeatureFlag.setEnabled(Feature.TEST_FREE_FEATURE, true)
        assertFalse(FeatureFlag.isEnabled(Feature.TEST_FREE_FEATURE, immutable = true))
    }
}
