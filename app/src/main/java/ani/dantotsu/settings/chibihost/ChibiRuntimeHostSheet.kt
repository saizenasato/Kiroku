package ani.dantotsu.settings.chibihost

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.databinding.DialogChibiRuntimeHostBinding
import ani.dantotsu.extensions.chibi.ChibiRuntimeHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runtime Bridge Setup sheet: shows whether the Chibi runtime host is
 * installed, which version it runs, and installs/updates it from the
 * project's GitHub releases.
 */
class ChibiRuntimeHostSheet : BottomSheetDialogFragment() {

    private var _binding: DialogChibiRuntimeHostBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogChibiRuntimeHostBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.chibiSheetClose.setOnClickListener { dismiss() }
        binding.chibiDone.setOnClickListener { dismiss() }
        binding.chibiReleases.setOnClickListener { openReleases() }
        binding.chibiSelectRelease.setOnClickListener { openReleases() }
        binding.chibiInstall.setOnClickListener { installHost() }

        lifecycleScope.launch { renderStatus() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private suspend fun renderStatus() {
        val context = requireContext().applicationContext
        val installedVersion = withContext(Dispatchers.IO) {
            ChibiRuntimeHost.installedHostVersion(context)
        }
        val installed = installedVersion != null
        val outdated = installed && installedVersion != ChibiRuntimeHost.HOST_VERSION

        val accent = when {
            !installed -> 0xFFFF9800.toInt()
            outdated -> 0xFFFFC107.toInt()
            else -> 0xFF4CAF50.toInt()
        }
        binding.chibiStatusTitle.text = when {
            !installed -> "Runtime Not Installed"
            outdated -> "Runtime Update Available"
            else -> "Runtime Installed & Active"
        }
        binding.chibiStatusTitle.setTextColor(accent)
        binding.chibiStatusIcon.text = if (installed && !outdated) "\u2713" else "!"
        binding.chibiStatusIcon.setTextColor(accent)
        binding.chibiStatusVersion.text = when {
            !installed -> "Install it to load Aniyomi extensions"
            else -> "v$installedVersion"
        }
        binding.chibiInstall.text = when {
            !installed -> "Download & Install (v${ChibiRuntimeHost.HOST_VERSION})"
            outdated -> "Update Available (v${ChibiRuntimeHost.HOST_VERSION})"
            else -> "Reinstall Runtime"
        }
    }

    private fun installHost() {
        val context = requireContext().applicationContext
        binding.chibiInstall.isEnabled = false
        Toast.makeText(context, "Downloading runtime host…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val started = withContext(Dispatchers.IO) { ChibiRuntimeHost.installHost(context) }
            binding.chibiInstall.isEnabled = true
            Toast.makeText(
                context,
                if (started) "Confirm the install in the system dialog"
                else "Could not download the runtime host",
                Toast.LENGTH_LONG,
            ).show()
            renderStatus()
        }
    }

    private fun openReleases() {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(ChibiRuntimeHost.HOST_RELEASES_URL),
        )
        runCatching { startActivity(intent) }
    }
}
