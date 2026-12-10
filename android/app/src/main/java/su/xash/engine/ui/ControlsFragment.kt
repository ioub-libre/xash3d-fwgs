package su.xash.engine.ui

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import su.xash.engine.databinding.FragmentControlsBinding
import su.xash.engine.util.Prefs
import java.io.File
import java.io.FileOutputStream

class ControlsFragment : Fragment() {
    private var _binding: FragmentControlsBinding? = null
    private val binding get() = _binding!!
    private var selectedButtonTextureName = "fire.png"

    private val pickIconLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { copyCustomButtonIcon(it, selectedButtonTextureName) }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentControlsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // 1. الحساسية العامة وحساسية القناصة (AWP Zoom)
        binding.seekTouchSensitivity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val sens = (progress.coerceAtLeast(5)) / 10.0
                binding.tvTouchSensitivityLabel.text = "General Look Sensitivity ($sens)"
                if (fromUser) writeEngineConfig("touch_sensitivity", sens.toString())
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.seekZoomSensitivity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val zoom = (progress.coerceAtLeast(10)) / 50.0
                binding.tvZoomSensitivityLabel.text = "AWP / Sniper Scope Sensitivity Ratio ($zoom)"
                if (fromUser) writeEngineConfig("zoom_sensitivity_ratio", zoom.toString())
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // 2. الجيروسكوب والأنالوج المخفي
        binding.switchGyroscope.setOnCheckedChangeListener { _, isChecked ->
            writeEngineConfig("gyro_enable", if (isChecked) "1" else "0")
        }

        binding.switchInvisibleAnalog.setOnCheckedChangeListener { _, isChecked ->
            writeEngineConfig("touch_move_indicator", if (isChecked) "0" else "1")
        }

        // 3. مخصص مؤشر التصويب (Crosshair Customizer)
        binding.btnCrossSmall.setOnClickListener { writeEngineConfig("cl_crosshair_size", "\"small\"") }
        binding.btnCrossMedium.setOnClickListener { writeEngineConfig("cl_crosshair_size", "\"medium\"") }
        binding.btnCrossLarge.setOnClickListener { writeEngineConfig("cl_crosshair_size", "\"large\"") }

        binding.btnCrossColorGreen.setOnClickListener { writeEngineConfig("cl_crosshair_color", "\"50 250 50\"") }
        binding.btnCrossColorCyan.setOnClickListener { writeEngineConfig("cl_crosshair_color", "\"50 250 250\"") }
        binding.btnCrossColorYellow.setOnClickListener { writeEngineConfig("cl_crosshair_color", "\"250 250 50\"") }
        binding.btnCrossColorRed.setOnClickListener { writeEngineConfig("cl_crosshair_color", "\"250 50 50\"") }

        binding.switchStaticCrosshair.setOnCheckedChangeListener { _, isChecked ->
            writeEngineConfig("cl_dynamiccrosshair", if (isChecked) "0" else "1")
        }

        // 4. البوني هوب الذكي (Smart Bhop)
        binding.switchSmartBhop.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                writeEngineConfig("alias +smartbhop \"alias _special @bhop;@bhop\"; alias -smartbhop \"alias _special\"; alias @bhop \"+jump;wait;-jump;wait;special\"; bind SPACE +smartbhop", "")
            } else {
                writeEngineConfig("bind SPACE +jump", "")
            }
        }

        // 5. تغيير أيقونة أي زر من معرض الصور (GDroid Style)
        binding.btnCustomTouchIcons.setOnClickListener {
            val buttons = arrayOf("Fire Button (fire.png)", "Jump / Bhop Button (jump.png)", "Crouch Button (crouch.png)", "Scope Button (use.png)", "Reload Button (reload.png)", "Quick Switch (invnext.png)")
            val files = arrayOf("fire.png", "jump.png", "crouch.png", "use.png", "reload.png", "invnext.png")
            AlertDialog.Builder(requireContext())
                .setTitle("Select Button to Customize")
                .setItems(buttons) { _, which ->
                    selectedButtonTextureName = files[which]
                    pickIconLauncher.launch("image/png")
                }
                .show()
        }

        // 6. فتح محرر المحرك الأصلي لإضافة أزرار جديدة
        binding.btnOpenEngineTouchEditor.setOnClickListener {
            writeEngineConfig("touch_enabledit", "1")
            Toast.makeText(requireContext(), "Touch Editor Enabled! Launch game to edit buttons.", Toast.LENGTH_LONG).show()
        }

        // 7. الحفظ والاستعادة
        binding.btnBackupHud.setOnClickListener {
            backupTouchConfig()
        }

        binding.btnResetHud.setOnClickListener {
            writeEngineConfig("touch_reset", "1")
            Toast.makeText(requireContext(), "HUD Reset to Default!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun writeEngineConfig(key: String, value: String) {
        try {
            val gameDir = File(Prefs(requireContext()).gamePath, "cstrike")
            if (!gameDir.exists()) gameDir.mkdirs()
            val cfgFile = File(gameDir, "userconfig.cfg")
            val line = if (value.isEmpty()) "$key\n" else "$key $value\n"
            cfgFile.appendText(line)
        } catch (_: Exception) { }
    }

    private fun copyCustomButtonIcon(uri: Uri, targetName: String) {
        try {
            val touchDir = File(Prefs(requireContext()).gamePath, "valve/touch_default")
            if (!touchDir.exists()) touchDir.mkdirs()
            val outFile = File(touchDir, targetName)
            requireContext().contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output -> input.copyTo(output) }
            }
            Toast.makeText(requireContext(), "Custom icon applied to $targetName!", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Failed to apply icon", Toast.LENGTH_SHORT).show()
        }
    }

    private fun backupTouchConfig() {
        try {
            val base = File(Prefs(requireContext()).gamePath)
            val src = File(base, "cstrike/touch.cfg")
            val dst = File(base, "cstrike/touch_backup.cfg")
            if (src.exists()) {
                src.copyTo(dst, overwrite = true)
                Toast.makeText(requireContext(), "HUD Backup Saved (touch_backup.cfg)!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(requireContext(), "No custom touch.cfg found yet.", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) { }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
