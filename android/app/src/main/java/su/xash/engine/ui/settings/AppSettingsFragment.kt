package su.xash.engine.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import su.xash.engine.databinding.FragmentAppSettingsBinding
import su.xash.engine.util.Prefs
import java.io.File
import java.io.FileOutputStream

class AppSettingsFragment : Fragment() {
	private var _binding: FragmentAppSettingsBinding? = null
	private val binding get() = _binding!!

	private val pickConfigLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
		uri?.let { importProConfigFile(it) }
	}

	private val pickFolderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
		uri?.let { treeUri ->
			val path = "/storage/emulated/0/" + (treeUri.lastPathSegment?.substringAfter(':') ?: "xash")
			Prefs(requireContext()).gamePath = path
			binding.tvSettingsGamePath.text = path
			Toast.makeText(requireContext(), "Game path updated to: $path", Toast.LENGTH_LONG).show()
		}
	}

	override fun onCreateView(
		inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
	): View {
		_binding = FragmentAppSettingsBinding.inflate(inflater, container, false)
		return binding.root
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		childFragmentManager.beginTransaction()
			.add(binding.settingsFragment.id, AppSettingsPreferenceFragment())
			.commit()

		val prefs = requireContext().getSharedPreferences("realcsm_prefs", Context.MODE_PRIVATE)
		binding.tvSettingsGamePath.text = Prefs(requireContext()).gamePath

		// 1. تغيير مسار اللعبة
		binding.btnChangeGamePath.setOnClickListener {
			try {
				pickFolderLauncher.launch(null)
			} catch (_: Exception) {
				Toast.makeText(requireContext(), "Use FILES section to manage folders", Toast.LENGTH_SHORT).show()
			}
		}

		// 2. ملء الشاشة والتمدد (Stretch)
		binding.switchStretchScreen.isChecked = prefs.getBoolean("stretch_screen", true)
		binding.switchStretchScreen.setOnCheckedChangeListener { _, isChecked ->
			prefs.edit().putBoolean("stretch_screen", isChecked).apply()
			writeEngineVideoConfig("vid_stretch", if (isChecked) "1" else "0")
		}

		// 3. مغير الدقة المخصص + زر APPLY
		binding.etResoWidth.setText(prefs.getString("reso_w", "800"))
		binding.etResoHeight.setText(prefs.getString("reso_h", "600"))

		binding.btnApplyReso.setOnClickListener {
			val w = binding.etResoWidth.text.toString().trim().ifEmpty { "800" }
			val h = binding.etResoHeight.text.toString().trim().ifEmpty { "600" }
			applyCustomResolution(w, h)
		}

		binding.btnReso800.setOnClickListener {
			binding.etResoWidth.setText("800")
			binding.etResoHeight.setText("600")
			applyCustomResolution("800", "600")
		}

		binding.btnReso1024.setOnClickListener {
			binding.etResoWidth.setText("1024")
			binding.etResoHeight.setText("768")
			applyCustomResolution("1024", "768")
		}

		binding.btnResoNative.setOnClickListener {
			val dm = resources.displayMetrics
			val w = dm.widthPixels.toString()
			val h = dm.heightPixels.toString()
			binding.etResoWidth.setText(w)
			binding.etResoHeight.setText(h)
			applyCustomResolution(w, h)
		}

		// 4. استيراد ملف إعدادات المحترفين (.CFG)
		binding.btnImportProConfig.setOnClickListener {
			pickConfigLauncher.launch("*/*")
		}

		// 5. إظهار أو إخفاء إعدادات المحرك الأصلية المتقدمة
		binding.btnOpenClassicSettings.setOnClickListener {
			binding.settingsFragment.visibility =
				if (binding.settingsFragment.visibility == View.VISIBLE) View.GONE else View.VISIBLE
		}
	}

	private fun applyCustomResolution(w: String, h: String) {
		val prefs = requireContext().getSharedPreferences("realcsm_prefs", Context.MODE_PRIVATE)
		val stretch = if (binding.switchStretchScreen.isChecked) " (Stretch)" else ""
		prefs.edit()
			.putString("reso_w", w)
			.putString("reso_h", h)
			.putString("custom_reso", "${w}x${h}$stretch")
			.apply()

		writeEngineVideoConfig("vid_width", w)
		writeEngineVideoConfig("vid_height", h)
		writeEngineVideoConfig("vid_mode", "-1")
		Toast.makeText(requireContext(), "Resolution Applied: ${w}x${h}$stretch ✔", Toast.LENGTH_SHORT).show()
	}

	private fun writeEngineVideoConfig(key: String, value: String) {
		try {
			val gameDir = File(Prefs(requireContext()).gamePath, "cstrike")
			if (!gameDir.exists()) gameDir.mkdirs()
			val cfgFile = File(gameDir, "userconfig.cfg")
			cfgFile.appendText("$key $value\n")
		} catch (_: Exception) { }
	}

	private fun importProConfigFile(uri: Uri) {
		try {
			val gameDir = File(Prefs(requireContext()).gamePath, "cstrike")
			if (!gameDir.exists()) gameDir.mkdirs()
			val targetCfg = File(gameDir, "userconfig.cfg")
			if (targetCfg.exists()) {
				targetCfg.copyTo(File(gameDir, "userconfig_old_backup.cfg"), overwrite = true)
			}
			requireContext().contentResolver.openInputStream(uri)?.use { input ->
				FileOutputStream(targetCfg).use { output -> input.copyTo(output) }
			}
			Toast.makeText(requireContext(), "Pro Config (.CFG) loaded & activated!", Toast.LENGTH_LONG).show()
		} catch (e: Exception) {
			Toast.makeText(requireContext(), "Failed to load .cfg file", Toast.LENGTH_SHORT).show()
		}
	}

	override fun onDestroyView() {
		super.onDestroyView()
		_binding = null
	}
}
