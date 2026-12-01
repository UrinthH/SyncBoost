package com.syncboost.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView

/** One square card per game in the swipe row. The size and spacing come from the screen. */
class GameAdapter(
    private val games: List<GameApp>,
    private val itemSize: Int,
    private val gap: Int,
    private val onTap: (Int) -> Unit
) : RecyclerView.Adapter<GameAdapter.Holder>() {

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.gameIcon)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_game, parent, false)
        view.layoutParams = RecyclerView.LayoutParams(itemSize, itemSize).apply {
            marginStart = gap
            marginEnd = gap
        }
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.icon.setImageDrawable(games[position].icon)
        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) onTap(pos)
        }
    }

    override fun getItemCount() = games.size
}
