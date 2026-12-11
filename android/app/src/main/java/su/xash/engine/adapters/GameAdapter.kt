package su.xash.engine.adapters

import android.app.AlertDialog
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.navigation.fragment.NavHostFragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import su.xash.engine.R
import su.xash.engine.databinding.CardGameBinding
import su.xash.engine.model.Game
import su.xash.engine.ui.library.LibraryFragment
import su.xash.engine.ui.library.LibraryViewModel
import su.xash.engine.util.Prefs
import java.io.File

class GameAdapter(private val libraryViewModel: LibraryViewModel) :
	ListAdapter<Game, GameAdapter.GameViewHolder>(DiffCallback()) {

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GameAdapter.GameViewHolder {
		val binding = CardGameBinding.inflate(LayoutInflater.from(parent.context), parent, false)
		return GameViewHolder(binding)
	}

	override fun onBindViewHolder(holder: GameAdapter.GameViewHolder, position: Int) {
		return holder.bind(getItem(position))
	}

	fun gameAt(position: Int): Game = getItem(position)

	private class DiffCallback : DiffUtil.ItemCallback<Game>() {
		override fun areItemsTheSame(oldItem: Game, newItem: Game): Boolean {
			return oldItem.basedir == newItem.basedir
		}

		override fun areContentsTheSame(oldItem: Game, newItem: Game): Boolean {
			return oldItem.basedir == newItem.basedir &&
				oldItem.title == newItem.title &&
				oldItem.iconSignature == newItem.iconSignature &&
				oldItem.coverSignature == newItem.coverSignature &&
				(oldItem.icon == null) == (newItem.icon == null) &&
				(oldItem.cover == null) == (newItem.cover == null)
		}
	}

	inner class GameViewHolder(val binding: CardGameBinding) :
		RecyclerView.ViewHolder(binding.root) {
		fun bind(game: Game) {
			binding.apply {
				gameTitle.text = game.title
				deleteOverlay.visibility = View.GONE

				if (game.icon != null) {
					gameIcon.visibility = View.VISIBLE
					gameIcon.setImageBitmap(game.icon)
				} else {
					gameIcon.visibility = View.GONE
				}

				if (game.cover != null) {
					gameCover.visibility = View.VISIBLE
					gameCover.setImageBitmap(game.cover)
				} else {
					gameCover.visibility = View.GONE
				}

				// 1. الضغط العادي: يفتح شاشة التفاصيل المنبثقة (PLAY + ADDONS + INFO)
				root.setOnClickListener {
					if (deleteOverlay.visibility == View.VISIBLE) {
						deleteOverlay.visibility = View.GONE
						return@setOnClickListener
					}
					val selected = currentGame() ?: return@setOnClickListener
					val activity = itemView.context as? FragmentActivity
					val navHost = activity?.supportFragmentManager?.findFragmentById(R.id.fragmentContainerView) as? NavHostFragment
					val libraryFrag = navHost?.childFragmentManager?.fragments?.firstOrNull { it is LibraryFragment } as? LibraryFragment
					if (libraryFrag != null) {
						libraryFrag.openGameDetails(selected)
					} else {
						libraryViewModel.startEngine(itemView.context, selected)
					}
				}

				// 2. الضغط المطول: يظهر زر سلة المهملات للحذف
				root.setOnLongClickListener {
					deleteOverlay.visibility = View.VISIBLE
					true
				}

				// 3. الضغط على سلة المهملات: يحذف اللعبة/المود بعد التأكيد
				btnDeleteGameCard.setOnClickListener {
					val selected = currentGame() ?: return@setOnClickListener
					AlertDialog.Builder(itemView.context)
						.setTitle("Delete ${selected.title}?")
						.setMessage("Are you sure you want to remove this game/mod folder?")
						.setPositiveButton("DELETE") { _, _ ->
							val targetDir = File(Prefs.getGamePath(itemView.context), selected.basedir.name)
							targetDir.deleteRecursively()
							deleteOverlay.visibility = View.GONE
							libraryViewModel.reloadGames()
							Toast.makeText(itemView.context, "${selected.title} deleted!", Toast.LENGTH_SHORT).show()
						}
						.setNegativeButton("CANCEL") { _, _ ->
							deleteOverlay.visibility = View.GONE
						}
						.show()
				}

				launchButton.setOnClickListener {
					val selected = currentGame() ?: return@setOnClickListener
					libraryViewModel.startEngine(itemView.context, selected)
				}
			}
		}

		private fun currentGame(): Game? {
			val position = bindingAdapterPosition
			if (position == RecyclerView.NO_POSITION) return null
			return gameAt(position)
		}
	}
}
