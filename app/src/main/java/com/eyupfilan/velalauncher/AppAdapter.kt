package com.eyupfilan.velalauncher

import android.content.pm.LauncherApps
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView

class AppAdapter(
    private val launcherApps: LauncherApps,
    private val isDock: Boolean,
    private val onAppClick: (AppInfo) -> Unit,
    private val onAppLongClick: (View, AppInfo) -> Unit
) : ListAdapter<AppInfo, AppAdapter.AppViewHolder>(DiffCallback) {

    class AppViewHolder(view: View, private val isDock: Boolean) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(if (isDock) R.id.dockIcon else R.id.appIcon)
        val label: TextView? = if (isDock) null else view.findViewById(R.id.appLabel)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val layoutRes = if (isDock) R.layout.item_dock_app else R.layout.item_app
        val view = LayoutInflater.from(parent.context).inflate(layoutRes, parent, false)
        return AppViewHolder(view, isDock)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        val app = getItem(position)
        val density = holder.itemView.resources.displayMetrics.densityDpi

        holder.label?.text = app.label
        val cached = IconCache.get(app.componentKey)
        if (cached != null) {
            holder.icon.setImageDrawable(cached)
        } else {
            holder.icon.setImageDrawable(IconCache.load(launcherApps, app, density))
        }

        holder.itemView.setOnClickListener {
            holder.itemView.animate()
                .scaleX(0.92f).scaleY(0.92f).setDuration(70)
                .withEndAction {
                    holder.itemView.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
                    onAppClick(app)
                }.start()
        }

        holder.itemView.setOnLongClickListener { view ->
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
