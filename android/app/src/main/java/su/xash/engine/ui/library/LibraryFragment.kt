package su.xash.engine.ui.library

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.MenuProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import su.xash.engine.BuildConfig
import su.xash.engine.R
import su.xash.engine.adapters.GameAdapter
import su.xash.engine.databinding.FragmentLibraryBinding
import su.xash.engine.model.Game
import su.xash.engine.util.Prefs
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader

class LibraryFragment : Fragment(), MenuProvider {
	private var _binding: FragmentLibraryBinding? = null
	private val binding get() = _binding!!

	private val libraryViewModel: LibraryViewModel by activityViewModels()
	private var allGamesList: List<Game> = emptyList()
	private var selectedGameForDetails: Game? = null
	private var pendingAddonSubFolder = "models"

	private val addonPickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
		uri?.let { installAddonFile(it) }
	}

	private val requiredPermissions = arrayOf(
		Manifest.permission.READ_EXTERNAL_STORAGE,
		Manifest.permission.WRITE_EXTERNAL_STORAGE
	)

	private val requestPermissionLauncher = registerForActivityResult(
		ActivityResultContracts.RequestMultiplePermissions()
	) { }

	private fun checkStoragePermissions(): Boolean {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			if (!Environment.isExternalStorageManager()) {
				MaterialAlertDialogBuilder(requireContext()).apply {
					setTitle(R.string.file_access_required)
					setMessage(R.string.file_access_message)
					setPositiveButton(R.string.open_settings) { _, _ ->
						startActivity(
							Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).setData(
								Uri.fromParts("package", BuildConfig.APPLICATION_ID, null)
							)
						)
					}
					setNeutralButton(R.string.done_check_permissions) { _, _ ->
						if (checkStoragePermissions()) {
							libraryViewModel.reloadGames()
						}
					}
					setCancelable(false)
					show()
					return false
				}
			} else {
				return true
			}
		} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
			val permissionsNeeded = requiredPermissions.filter {
				ContextCompat.checkSelfPermission(requireContext(), it) != PackageManager.PERMISSION_GRANTED
			}.toTypedArray()

			if (permissionsNeeded.isNotEmpty()) {
				val showRationale = permissionsNeeded.any {
					ActivityCompat.shouldShowRequestPermissionRationale(requireActivity(), it)
				}

				MaterialAlertDialogBuilder(requireContext()).apply {
					setTitle(R.string.external_storage_required)
					setMessage(R.string.external_storage_message)
					setPositiveButton(R.string.open_settings) { _, _ ->
						if (showRationale) {
							requestPermissionLauncher.launch(permissionsNeeded)
						} else {
							val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
								data = Uri.fromParts("package", requireContext().packageName, null)
							}
							startActivity(intent)
						}
					}
					setNeutralButton(R.string.done_check_permissions) { _, _ ->
						if (checkStoragePermissions()) {
							libraryViewModel.reloadGames()
						}
					}
					setCancelable(false)
					show()
				}
				return false
			} else {
				return true
			}
		} else {
			return true
		}
	}

	override fun onCreateView(
		inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
	): View {
		_binding = FragmentLibraryBinding.inflate(inflater, container, false)

		val adapter = GameAdapter(libraryViewModel)
		binding.gamesList.adapter = adapter

		requireActivity().addMenuProvider(this, viewLifecycleOwner, Lifecycle.State.RESUMED)

		return binding.root
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)

		libraryViewModel.installedGames.observe(viewLifecycleOwner) { games ->
			allGamesList = games
			binding.tvLibraryHeader.text = "MY LIBRARY (${games.size})"
			(binding.gamesList.adapter as GameAdapter).submitList(games)
		}

		// 1. شريط البحث الفوري
		binding.etSearchGame.addTextChangedListener(object : TextWatcher {
			override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
			override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
				val query = s?.toString()?.trim()?.lowercase() ?: ""
				val filtered = if (query.isEmpty()) allGamesList
				else allGamesList.filter { it.title.lowercase().contains(query) || it.basedir.lowercase().contains(query) }
				(binding.gamesList.adapter as GameAdapter).submitList(filtered)
			}
			override fun afterTextChanged(s: Editable?) {}
		})

		// 2. زر إضافة لعبة سريعة -> يفتح مدير الملفات المدمج
		binding.btnAddGameQuick.setOnClickListener {
			try {
				findNavController().navigate(R.id.filesFragment)
			} catch (_: Exception) { }
		}

		// 3. تيرمينال / كونسول CS2 المنبثق
		binding.btnOpenTerminal.setOnClickListener {
			binding.terminalOverlay.visibility = View.VISIBLE
		}

		binding.btnCloseTerminal.setOnClickListener {
			binding.terminalOverlay.visibility = View.GONE
		}

		binding.btnRunTerminalCmd.setOnClickListener {
			val cmd = binding.etTerminalInput.text.toString().trim()
			if (cmd.isNotEmpty()) {
				binding.etTerminalInput.setText("")
				executeLinuxCommand(cmd)
			}
		}

		// 4. أزرار شاشة تفاصيل اللعبة المنبثقة
		binding.btnCloseDetails.setOnClickListener {
			binding.gameDetailsOverlay.visibility = View.GONE
		}

		binding.btnDetailPlay.setOnClickListener {
			selectedGameForDetails?.let { game ->
				game.startEngine(requireContext())
			}
		}

		binding.btnDetailAddons.setOnClickListener {
			showAddonsDialog()
		}
	}

	fun openGameDetails(game: Game) {
		selectedGameForDetails = game
		binding.tvDetailGameTitle.text = game.title
		binding.tvInfoFolder.text = game.basedir

		val baseDir = File(Prefs(requireContext()).gamePath, game.basedir)
		val sizeMb = calculateFolderSizeMb(baseDir)
		binding.tvInfoSize.text = "$sizeMb MB"

		val isComplete = File(baseDir, "liblist.gam").exists()
		binding.tvInfoStatus.text = if (isComplete) "COMPLETE ✔" else "MISSING FILES"
		binding.tvInfoStatus.setTextColor(
			android.graphics.Color.parseColor(if (isComplete) "#75B022" else "#C93B3B")
		)

		val prefs = requireContext().getSharedPreferences("realcsm_prefs", android.content.Context.MODE_PRIVATE)
		val customReso = prefs.getString("custom_reso", "Native (Stretch)") ?: "Native (Stretch)"
		binding.tvInfoReso.text = customReso
		binding.tvInfoRenderer.text = "GL4ES / OpenGL"

		val refreshRate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			requireActivity().display?.refreshRate?.toInt() ?: 60
		} else {
			@Suppress("DEPRECATION")
			requireActivity().windowManager.defaultDisplay.refreshRate.toInt()
		}
		binding.tvInfoHz.text = "$refreshRate Hz"

		binding.gameDetailsOverlay.visibility = View.VISIBLE
	}

	private fun showAddonsDialog() {
		val game = selectedGameForDetails ?: return
		val options = arrayOf(
			"+ Install Weapon / Player Skin (.mdl)",
			"+ Install Custom Map (.bsp)",
			"+ Install Sound / Radio (.wav / .mp3)",
			"Reset Custom Addons"
		)
		AlertDialog.Builder(requireContext())
			.setTitle("${game.title} — ADDONS")
			.setItems(options) { _, which ->
				when (which) {
					0 -> { pendingAddonSubFolder = "models"; addonPickerLauncher.launch("*/*") }
					1 -> { pendingAddonSubFolder = "maps"; addonPickerLauncher.launch("*/*") }
					2 -> { pendingAddonSubFolder = "sound"; addonPickerLauncher.launch("*/*") }
					3 -> {
						val customDir = File(Prefs(requireContext()).gamePath, "${game.basedir}/addons")
						customDir.deleteRecursively()
						Toast.makeText(requireContext(), "Addons reset!", Toast.LENGTH_SHORT).show()
					}
				}
			}
			.show()
	}

	private fun installAddonFile(uri: Uri) {
		val game = selectedGameForDetails ?: return
		try {
			var fileName = "addon_file"
			requireContext().contentResolver.query(uri, null, null, null, null)?.use { cursor ->
				val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
				if (cursor.moveToFirst() && idx >= 0) fileName = cursor.getString(idx)
			}
			val destDir = File(Prefs(requireContext()).gamePath, "${game.basedir}/$pendingAddonSubFolder")
			if (!destDir.exists()) destDir.mkdirs()
			val outFile = File(destDir, fileName)
			requireContext().contentResolver.openInputStream(uri)?.use { input ->
				FileOutputStream(outFile).use { output -> input.copyTo(output) }
			}
			Toast.makeText(requireContext(), "Installed $fileName to $pendingAddonSubFolder!", Toast.LENGTH_LONG).show()
		} catch (e: Exception) {
			Toast.makeText(requireContext(), "Failed to install addon", Toast.LENGTH_SHORT).show()
		}
	}

	private fun calculateFolderSizeMb(dir: File): Long {
		if (!dir.exists()) return 0
		var size = 0L
		dir.walkTopDown().forEach { if (it.isFile) size += it.length() }
		return size / (1024 * 1024)
	}

	private fun executeLinuxCommand(cmd: String) {
		binding.tvTerminalOutput.append("\n$ $cmd\n")
		if (cmd == "clear") {
			binding.tvTerminalOutput.text = "root@realcsm:/storage/emulated/0/xash# ready...\n"
			return
		}
		lifecycleScope.launch(Dispatchers.IO) {
			val output = try {
				val workDir = File(Prefs(requireContext()).gamePath)
				if (!workDir.exists()) workDir.mkdirs()
				val process = ProcessBuilder("/system/bin/sh", "-c", cmd)
					.directory(workDir)
					.redirectErrorStream(true)
					.start()
				val reader = BufferedReader(InputStreamReader(process.inputStream))
				val result = reader.readText()
				process.waitFor()
				result.ifEmpty { "(done)" }
			} catch (e: Exception) {
				"Error: ${e.message}"
			}
			withContext(Dispatchers.Main) {
				binding.tvTerminalOutput.append("$output\n")
			}
		}
	}

	override fun onDestroyView() {
		super.onDestroyView()
		_binding = null
	}

	override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
		menuInflater.inflate(R.menu.menu_library, menu)
	}

	override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
		if (menuItem.itemId == R.id.action_settings) {
			findNavController().navigate(R.id.action_libraryFragment_to_appSettingsFragment)
		}
		return false
	}

	override fun onResume() {
		super.onResume()
		if (checkStoragePermissions()) {
			libraryViewModel.reloadGames()
		}
	}
}
