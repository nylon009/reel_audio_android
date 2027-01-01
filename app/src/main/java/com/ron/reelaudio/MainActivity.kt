package com.ron.reelaudio

import com.ron.reelaudio.util.observe

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.ron.reelaudio.databinding.ActivityMainBinding
import com.ron.reelaudio.domain.playback.PlaybackEngine
import com.ron.reelaudio.ui.agreement.AgreementActivity
import com.ron.reelaudio.ui.channels.ChannelsFragment
import com.ron.reelaudio.ui.favorites.FavoritesFragment
import com.ron.reelaudio.ui.local.LocalFragment
import com.ron.reelaudio.ui.search.SearchFragment
import com.ron.reelaudio.ui.settings.SettingsFragment
import com.ron.reelaudio.util.LogUtil

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var currentTag: String = TAG_FAVORITES

    override fun onCreate(savedInstanceState: Bundle?) {
        val start = SystemClock.elapsedRealtime()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val playbackStart = SystemClock.elapsedRealtime()
        PlaybackEngine.getInstance().initialize(this)
        LogUtil.i(TAG, "PlaybackEngine init ${SystemClock.elapsedRealtime() - playbackStart}ms")
        requestNotificationPermission()

        val restoredTag = savedInstanceState?.getString(KEY_TAG) ?: TAG_FAVORITES
        val initialTag = TAB_TAGS.values.firstOrNull { it == restoredTag } ?: TAG_FAVORITES
        currentTag = initialTag
        val initialItem = TAB_TAGS.entries.firstOrNull { it.value == initialTag }?.key
            ?: R.id.nav_favorites
        binding.bottomNav.selectedItemId = initialItem
        showTab(initialTag)

        binding.bottomNav.setOnItemSelectedListener { item ->
            showTab(TAB_TAGS[item.itemId] ?: TAG_FAVORITES)
            true
        }

        PlaybackEngine.getInstance().state.observe(this) { state ->
            val error = state.errorMessage
            if (!error.isNullOrBlank()) {
                Toast.makeText(this, error, Toast.LENGTH_SHORT).show()
                PlaybackEngine.getInstance().consumeError()
            }
        }

        showAgreementIfNeeded()
        LogUtil.i(TAG, "onCreate total=${SystemClock.elapsedRealtime() - start}ms")
    }

    private fun showAgreementIfNeeded() {
        if (AppGraph.preferences.hasAgreed) return
        val message = buildString {
            append(getString(R.string.agreement_welcome))
            append("\n\n")
            append(getString(R.string.agreement_features_title))
            append("\n")
            append(getString(R.string.agreement_feature_1))
            append("\n")
            append(getString(R.string.agreement_feature_2))
            append("\n")
            append(getString(R.string.agreement_feature_3))
            append("\n")
            append(getString(R.string.agreement_feature_4))
            append("\n\n")
            append(getString(R.string.agreement_agree_hint))
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.agreement_title)
            .setMessage(message)
            .setPositiveButton(R.string.agree) { _, _ -> AppGraph.preferences.hasAgreed = true }
            .setNegativeButton(R.string.disagree) { _, _ -> finishAffinity() }
            .setNeutralButton(R.string.agreement_terms_link, null)
            .setCancelable(false)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                startActivity(Intent(this, AgreementActivity::class.java))
            }
        }
        dialog.show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_TAG, currentTag)
    }

    private fun showTab(tag: String) {
        val start = SystemClock.elapsedRealtime()
        val manager = supportFragmentManager
        val existing = manager.findFragmentByTag(tag)
        if (tag == currentTag && existing != null) return
        val transaction = manager.beginTransaction().setReorderingAllowed(true)
        manager.fragments.forEach { transaction.hide(it) }
        if (existing == null) {
            transaction.add(R.id.nav_host, createFragment(tag), tag)
        } else {
            transaction.show(existing)
        }
        transaction.commit()
        currentTag = tag
        LogUtil.i(
            TAG,
            "showTab tag=$tag existing=${existing != null} " +
                "elapsed=${SystemClock.elapsedRealtime() - start}ms"
        )
    }

    private fun createFragment(tag: String): Fragment = when (tag) {
        TAG_LOCAL -> LocalFragment()
        TAG_CHANNELS -> ChannelsFragment()
        TAG_SEARCH -> SearchFragment()
        TAG_SETTINGS -> SettingsFragment()
        else -> FavoritesFragment()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(permission), REQUEST_NOTIFICATIONS)
        }
    }

    companion object {
        private const val TAG = "MainActivity"
        private const val KEY_TAG = "selected_tab"
        private const val REQUEST_NOTIFICATIONS = 1001

        private const val TAG_FAVORITES = "favorites"
        private const val TAG_LOCAL = "local"
        private const val TAG_CHANNELS = "channels"
        private const val TAG_SEARCH = "search"
        private const val TAG_SETTINGS = "settings"

        private val TAB_TAGS = mapOf(
            R.id.nav_favorites to TAG_FAVORITES,
            R.id.nav_local to TAG_LOCAL,
            R.id.nav_channels to TAG_CHANNELS,
            R.id.nav_search to TAG_SEARCH,
            R.id.nav_settings to TAG_SETTINGS
        )
    }
}

