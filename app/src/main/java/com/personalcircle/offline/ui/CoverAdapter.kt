package com.personalcircle.offline.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.personalcircle.offline.databinding.ItemCoverBinding

class CoverAdapter(
    private val touchListener: View.OnTouchListener
) : RecyclerView.Adapter<CoverAdapter.CoverViewHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CoverViewHolder =
        CoverViewHolder(ItemCoverBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: CoverViewHolder, position: Int) {
        holder.binding.coverRoot.setOnTouchListener(touchListener)
    }

    override fun getItemCount(): Int = 1

    class CoverViewHolder(val binding: ItemCoverBinding) : RecyclerView.ViewHolder(binding.root)
}
