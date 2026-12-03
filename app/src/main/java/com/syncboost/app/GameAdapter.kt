package com.syncboost.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** One card per game in the swipe row. The card size and spacing come from the screen. */
class GameAdapter(
    private val games: List<GameApp>,
    private val cardWidth: Int,
    private val cardHeight: Int,
    private val gap: Int,
    private val onTap: (Int) -> Unit
) : RecyclerView.Adapter<GameAdapter.Holder>() {

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val card: SlantFrame = view as SlantFrame
        val icon: ImageView = view.findViewById(R.id.gameIcon)
        val backdrop: ImageView = view.findViewById(R.id.gameBackdrop)
        val label: TextView = view.findViewById(R.id.gameLabel)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_game, parent, false)
        view.layoutParams = RecyclerView.LayoutParams(cardWidth, cardHeight).apply {
            marginStart = gap
            marginEnd = gap
        }
        // Side cards turn away from the viewer; a long camera distance keeps that gentle.
        view.cameraDistance = 14000f * parent.resources.displayMetrics.density
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val game = games[position]
        holder.icon.setImageDrawable(game.icon)
        holder.backdrop.setImageDrawable(game.icon.constantState?.newDrawable()?.mutate() ?: game.icon)
        holder.label.text = game.label
        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) onTap(pos)
        }
    }

    override fun getItemCount() = games.size
}
