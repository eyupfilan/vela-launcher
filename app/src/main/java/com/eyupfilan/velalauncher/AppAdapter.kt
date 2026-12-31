package com.eyupfilan.velalauncher

import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView

class AppAdapter(
    private val onAppClick: (AppInfo) -> Unit,
    private val onAppLongClick: (View, AppInfo) -> Unit
) : ListAdapter<AppInfo, AppAdapter.AppViewHolder>(DiffCallback) {

    class AppViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val label: TextView = view.findViewById(R.id.appLabel)
        val favoriteDot: View = view.findViewById(R.id.favoriteDot)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        val app = getItem(position)
        holder.label.text = app.label
        holder.favoriteDot.visibility = if (app.isFavorite) View.VISIBLE else View.GONE

        holder.itemView.pivotX = 0f
        holder.itemView.setOnClickListener { view ->
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            SpringAnimation(view, DynamicAnimation.TRANSLATION_X, 24f).apply {
                spring = SpringForce(0f).apply {
                    stiffness = 600f
                    dampingRatio = 0.72f
                }
                addEndListener { _, _, _, _ -> onAppClick(app) }
                start()
            }
        }

        holder.itemView.setOnLongClickListener { view ->
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            onAppLongClick(view, app)
            true
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<AppInfo>() {
        override fun areItemsTheSame(oldItem: AppInfo, newItem: AppInfo): Boolean =
            oldItem.componentKey == newItem.componentKey

        override fun areContentsTheSame(oldItem: AppInfo, newItem: AppInfo): Boolean =
            oldItem == newItem
    }
}
