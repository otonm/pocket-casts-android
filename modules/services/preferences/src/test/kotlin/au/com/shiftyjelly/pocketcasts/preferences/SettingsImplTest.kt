package au.com.shiftyjelly.pocketcasts.preferences

import au.com.shiftyjelly.pocketcasts.models.to.RefreshState
import au.com.shiftyjelly.pocketcasts.models.type.Membership
import au.com.shiftyjelly.pocketcasts.models.type.MembershipFeature
import au.com.shiftyjelly.pocketcasts.payment.SubscriptionTier
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import android.provider.Settings as AndroidSettings

@Config(manifest = Config.NONE, sdk = [35])
@RunWith(RobolectricTestRunner::class)
class SettingsImplTest {
    private val publicPrefs = FakeSharedPreferences()
    private val privatePrefs = FakeSharedPreferences()

    init {
        AndroidSettings.Secure.putString(
            RuntimeEnvironment.getApplication().contentResolver,
            AndroidSettings.Secure.ANDROID_ID,
            "8bytesid",
        )
    }

    private val settings = SettingsImpl(
        sharedPreferences = publicPrefs,
        privatePreferences = privatePrefs,
        context = RuntimeEnvironment.getApplication(),
        moshi = Moshi.Builder()
            .add(
                Instant::class.java,
                object : JsonAdapter<Instant>() {
                    override fun fromJson(reader: JsonReader): Instant = Instant.parse(reader.nextString())
                    override fun toJson(writer: JsonWriter, value: Instant?) {
                        writer.value(value?.toString())
                    }
                },
            )
            .build(),
    )

    @Test
    fun `clearUserPreferences removes user keys from both preferences`() {
        settings.hideNotificationOnPause.set(true, updateModifiedAt = true)
        publicPrefs.edit().putString("SomeOtherKey", "value").commit()
        privatePrefs.edit().putString("SomePrivateKey", "value").commit()

        settings.clearUserPreferences()

        assertFalse(publicPrefs.contains("hideNotificationOnPause"))
        assertFalse(publicPrefs.contains("hideNotificationOnPauseModifiedAt"))
        assertFalse(publicPrefs.contains("SomeOtherKey"))
        assertFalse(privatePrefs.contains("SomePrivateKey"))
    }

    @Test
    fun `clearUserPreferences keeps the device level keys`() {
        publicPrefs.edit().putString(AccountConstants.ANON_ID_KEY, "anon").commit()
        publicPrefs.edit().putString(Settings.PREFERENCE_STORAGE_CHOICE, "choice").commit()
        publicPrefs.edit().putString(Settings.PREFERENCE_STORAGE_CHOICE_NAME, "name").commit()
        publicPrefs.edit().putString(Settings.PREFERENCE_STORAGE_CUSTOM_FOLDER, "folder").commit()
        settings.setMigratedVersionCode(42)

        settings.clearUserPreferences()

        assertTrue(publicPrefs.contains(AccountConstants.ANON_ID_KEY))
        assertTrue(publicPrefs.contains(Settings.PREFERENCE_STORAGE_CHOICE))
        assertTrue(publicPrefs.contains(Settings.PREFERENCE_STORAGE_CHOICE_NAME))
        assertTrue(publicPrefs.contains(Settings.PREFERENCE_STORAGE_CUSTOM_FOLDER))
        assertEquals(42, settings.getMigratedVersionCode())
    }

    @Test
    fun `clearUserPreferences resets the in-memory refresh state`() {
        settings.setRefreshState(RefreshState.Failed("boom"))
        assertTrue(settings.refreshStateFlow.value is RefreshState.Failed)

        settings.clearUserPreferences()

        assertTrue(settings.refreshStateFlow.value is RefreshState.Never)
    }

    @Test
    fun `clearUserPreferences keeps the processed sign out flag`() {
        settings.setFullySignedOut(false)

        settings.clearUserPreferences()

        assertFalse(settings.getFullySignedOut())
    }

    @Test
    fun `clearUserPreferences refreshes the in-memory setting values`() {
        settings.hideNotificationOnPause.set(true, updateModifiedAt = false)
        assertTrue(settings.hideNotificationOnPause.flow.value)

        settings.clearUserPreferences()

        assertFalse(settings.hideNotificationOnPause.flow.value)
    }

    @Test
    fun `cachedMembership is always Plus with all features`() {
        val membership = settings.cachedMembership.value
        assertEquals(SubscriptionTier.Plus, membership.subscription?.tier)
        assertTrue(membership.hasFeature(MembershipFeature.NoBannerAds))
        assertTrue(membership.hasFeature(MembershipFeature.NoDiscoverAds))
    }

    @Test
    fun `cachedMembership ignores writes`() {
        settings.cachedMembership.set(Membership.Empty, updateModifiedAt = false)
        assertEquals(SubscriptionTier.Plus, settings.cachedMembership.value.subscription?.tier)
        assertEquals(SubscriptionTier.Plus, settings.cachedSubscription.value?.tier)
    }
}
