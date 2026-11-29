package ani.dantotsu.settings.chibihost

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.databinding.DialogExtensionQuickGuideBinding
import ani.dantotsu.extensions.chibi.ChibiRuntimeHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Short explainer shown above the sources list the first time it is opened. */
class ExtensionQuickGuideSheet : BottomSheetDialogFragment() {

    private var _binding: DialogExtensionQuickGuideBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogExtensionQuickGuideBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.guideClose.setOnClickListener { dismissGuide() }
        binding.guideGotIt.setOnClickListener { dismissGuide() }
        binding.guideManage.setOnClickListener { openRuntimeSetup() }
        binding.guideManageEngines.setOnClickListener { openRuntimeSetup() }

        lifecycleScope.launch {
            val installed = withContext(Dispatchers.IO) {
                ChibiRuntimeHost.isHostInstalled(requireContext().applicationContext)
            }
            binding.guideStatusTitle.text =
                if (installed) "Extension Runtime Active" else "Extension Runtime Not Installed"
            val accent = if (installed) 0xFF4CAF50.toInt() else 0xFFFF9800.toInt()
            binding.guideStatusTitle.setTextColor(accent)
            binding.guideStatusIcon.setTextColor(accent)
            binding.guideStatusIcon.text = if (installed) "\u2713" else "!"
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun openRuntimeSetup() {
        dismiss()
        ChibiRuntimeHostSheet().show(parentFragmentManager, "chibiRuntimeHost")
    }

    private fun dismissGuide() {
        markSeen()
        dismiss()
    }

    companion object {
        private const val PREFS = "chibi_runtime"
        private const val KEY_GUIDE_SEEN = "quick_guide_seen"

        fun markSeen(context: android.content.Context) {
            context.getSharedPreferences(PREFS, 0).edit().putBoolean(KEY_GUIDE_SEEN, true).apply()
        }

        fun shouldShow(context: android.content.Context): Boolean =
            !context.getSharedPreferences(PREFS, 0).getBoolean(KEY_GUIDE_SEEN, false)
    }

    private fun markSeen() = markSeen(requireContext())
}
