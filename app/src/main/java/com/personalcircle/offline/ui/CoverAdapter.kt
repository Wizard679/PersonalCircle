package com.personalcircle.offline.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.personalcircle.offline.databinding.ItemCoverBinding

class CoverAdapter(
    private val touchListener: View.OnTouchListener
) : RecyclerView.Adapter<CoverAdapter.CoverViewHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CoverViewHolder {
        val binding = ItemCoverBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.coverRoot.setOnTouchListener(touchListener)
        return CoverViewHolder(binding)
    }

    override fun onBindViewHolder(holder: CoverViewHolder, position: Int) = Unit
    override fun getItemCount() = 1
    class CoverViewHolder(binding: ItemCoverBinding) : RecyclerView.ViewHolder(binding.root)
}
