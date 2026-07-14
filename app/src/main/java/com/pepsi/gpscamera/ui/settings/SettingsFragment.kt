package com.pepsi.gpscamera.ui.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.pepsi.gpscamera.R
import com.pepsi.gpscamera.storage.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Renders res/xml/root_preferences.xml. Every widget in that screen (ListPreference,
 * SeekBarPreference, EditTextPreference) persists automatically to the default
 * SharedPreferences file, which SettingsRepository observes — so no manual save logic
 * is needed here except for the one custom item (logo picker) that launches a system
 * image picker instead of showing an inline widget.
 */
@AndroidEntryPoint
class SettingsFragment : PreferenceFragmentCompat() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    private val pickLogoLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                // Persist read access across app restarts / device reboots.
                requireContext().contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                settingsRepository.updateLogoUri(uri.toString())
                updateLogoSummary(uri)
            }
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.root_preferences, rootKey)

        findPreference<Preference>("pref_logo_picker")?.setOnPreferenceClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            pickLogoLauncher.launch(intent)
            true
        }

        currentLogoUri()?.let { updateLogoSummary(Uri.parse(it)) }
    }

    private fun currentLogoUri(): String? =
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext())
            .getString(com.pepsi.gpscamera.utils.Constants.PREF_LOGO_URI, null)

    private fun updateLogoSummary(uri: Uri) {
        findPreference<Preference>("pref_logo_picker")?.summary = uri.lastPathSegment ?: uri.toString()
    }
}
