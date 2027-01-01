package com.ron.reelaudio.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.ron.reelaudio.AppGraph
import com.ron.reelaudio.R
import com.ron.reelaudio.databinding.FragmentSettingsBinding
import com.ron.reelaudio.domain.model.PlayOrder
import com.ron.reelaudio.ui.agreement.AgreementActivity
import com.ron.reelaudio.ui.nas.NasDialogs

class SettingsFragment : Fragment() {
    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.versionValue.text = appVersion()
        binding.feedbackRow.setOnClickListener { sendFeedback() }
        binding.playOrderRow.setOnClickListener { showPlayOrderDialog() }
        updatePlayOrderSummary()
        binding.nasRow.setOnClickListener { NasDialogs.showManage(requireContext()) }
        binding.agreementRow.setOnClickListener {
            startActivity(Intent(requireContext(), AgreementActivity::class.java))
        }
    }

    private fun updatePlayOrderSummary() {
        binding.playOrderValue.setText(
            when (AppGraph.preferences.playOrder) {
                PlayOrder.SEQUENTIAL -> R.string.play_order_sequential
                PlayOrder.RANDOM -> R.string.play_order_random
            }
        )
    }

    private fun showPlayOrderDialog() {
        val orders = arrayOf(PlayOrder.SEQUENTIAL, PlayOrder.RANDOM)
        val labels = orders.map {
            getString(
                when (it) {
                    PlayOrder.SEQUENTIAL -> R.string.play_order_sequential
                    PlayOrder.RANDOM -> R.string.play_order_random
                }
            )
        }.toTypedArray()
        val selected = orders.indexOf(AppGraph.preferences.playOrder).coerceAtLeast(0)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.settings_play_order)
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                AppGraph.preferences.playOrder = orders[which]
                updatePlayOrderSummary()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun appVersion(): String {
        return try {
            val info = requireContext().packageManager.getPackageInfo(requireContext().packageName, 0)
            info.versionName.orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun sendFeedback() {
        val email = getString(R.string.settings_feedback_email)
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")).apply {
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.app_name))
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), email, Toast.LENGTH_SHORT).show()
        }
    }
}
