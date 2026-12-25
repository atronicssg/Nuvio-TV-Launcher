package com.nuvio.tv.core.tmdb

import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.ProfileSettingsSyncService
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import dagger.Lazy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Carries the user's TMDB key with their account, so a new TV signed in to the same account needs no
 * re-entry. The key lives in the device store ([TmdbApiKeyProvider], never synced); this mirrors it
 * into every profile's synced "tmdb_settings" blob under [SYNCED_KEY], and adopts it from there when
 * this TV has none.
 *
 * - A key saved or removed on this TV is written to every profile's blob and pushed.
 * - A key that arrives in the active profile's blob on a TV with no key of its own is saved locally.
 * - A TV whose own key differs from the blob keeps its own and republishes it.
 *
 * The key travels in the account's settings blob like the other synced settings (an unlisted
 * TMDB key is free and carries no billing, but it is the user's credential).
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class TmdbKeySync @Inject constructor(
    private val keys: TmdbApiKeyProvider,
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager,
    private val settingsSync: Lazy<ProfileSettingsSyncService>
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncedKey = stringPreferencesKey(SYNCED_KEY)

    @Volatile private var lastDeviceKey: String? = null
    private val restoredProfiles = HashSet<Int>()

    fun start() {
        scope.launch {
            val profileKey = profileManager.activeProfileId.flatMapLatest { pid ->
                factory.get(pid, FEATURE).data.map { prefs -> pid to prefs[syncedKey].orEmpty() }
            }.distinctUntilChanged()
            combine(profileKey, keys.state.filterNotNull()) { profile, state -> profile to state.userKey }
                .collect { (profile, deviceKey) ->
                    try {
                        reconcile(profile.first, profile.second, deviceKey)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "TMDB key sync failed: ${e.javaClass.simpleName}")
                    }
                }
        }
    }

    private suspend fun reconcile(activeId: Int, profileKey: String, deviceKey: String) {
        val previous = lastDeviceKey
        lastDeviceKey = deviceKey
        when {
            // This TV's key changed (saved or removed here, or just adopted): the account follows.
            previous != null && previous != deviceKey -> publish(deviceKey)
            // A key arrived from the account and this TV has none.
            profileKey.isNotBlank() && deviceKey.isBlank() -> keys.save(profileKey)
            // This TV has a key the account does not (first run after the update, or a blob from an
            // older build): publish it, once per profile per run so two builds cannot ping-pong.
            deviceKey.isNotBlank() && profileKey != deviceKey && restoredProfiles.add(activeId) -> publish(deviceKey)
        }
    }

    /** Writes [key] (blank = remove) into every profile's blob and pushes the profiles the app does not push itself. */
    private suspend fun publish(key: String) {
        val active = profileManager.activeProfileId.value
        val ids = profileManager.profiles.value.map { it.id }.ifEmpty { listOf(active) }
        for (id in ids) {
            factory.get(id, FEATURE).edit { prefs ->
                if (key.isBlank()) prefs.remove(syncedKey) else prefs[syncedKey] = key
            }
        }
        for (id in ids) {
            if (id != active) settingsSync.get().pushCurrentProfileToRemote(id)
        }
    }

    private companion object {
        const val TAG = "TmdbKeySync"
        const val FEATURE = "tmdb_settings"
        const val SYNCED_KEY = "tmdb_user_api_key"
    }
}
