package com.eyupfilan.velalauncher.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.eyupfilan.velalauncher.data.AppInfo
import com.eyupfilan.velalauncher.data.IconCache

class SpotlightAdapter(
    private val onAppClick: (AppInfo) -> Unit,
    private val onAppLongClick: (View, AppInfo) -> Unit,
    private val onLoadIcon: (AppInfo, Int, (Bitmap?) -> Unit) -> Unit
) : ListAdapter<AppInfo, SpotlightAdapter.VH>(Diff) {

    private var accentColor = Color.parseColor("#7BD5F5")

    fun setAccent(color: Int) {
        accentColor = color
        notifyDataSetChanged()
    }

    class VH(
        root: LinearLayout,
        val icon: ImageView,
        val label: TextView,
        val badge: View
    ) : RecyclerView.ViewHolder(root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ctx = parent.context
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(12f), dp(9f), dp(14f), dp(9f))
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(4f)
            }
            background = GlassDrawableFactory.rippleCard(
                context = ctx,
                fill = Color.argb(30, 255, 255, 255),
                stroke = Color.argb(26, 255, 255, 255),
                rippleColor = accentColor,
                cornerDp = 16f
            )
        }

        val iconSize = dp(38f)
        val icon = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        row.addView(icon, LinearLayout.LayoutParams(iconSize, iconSize))

        val label = TextView(ctx).apply {
            textSize = 15f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12f)
            }
        }
        row.addView(label)

        val badge = View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(7f), dp(7f))
        }
        row.addView(badge)

        return VH(row, icon, label, badge)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val app = getItem(position)
        val d = holder.itemView.resources.displayMetrics.density
        val iconPx = (38f * d).toInt()

        holder.label.text = app.label
        holder.badge.visibility = if (app.isFocal) View.VISIBLE else View.GONE
        holder.badge.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(accentColor)
        }

        holder.icon.tag = app.componentKey
        val cached = IconCache.get(app.componentKey)
        if (cached != null && !cached.isRecycled) {
            holder.icon.setImageBitmap(cached)
        } else {
            holder.icon.setImageDrawable(null)
            onLoadIcon(app, iconPx) { bmp ->
                if (bmp != null && holder.icon.tag == app.componentKey) {
                    holder.icon.setImageBitmap(bmp)
                }
            }
        }

        holder.itemView.setOnClickListener { v ->
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onAppClick(app)
        }
        holder.itemView.setOnLongClickListener { v ->
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            onAppLongClick(v, app)
            true
        }
    }

    private object Diff : DiffUtil.ItemCallback<AppInfo>() {
        override fun areItemsTheSame(oldItem: AppInfo, newItem: AppInfo): Boolean =
            oldItem.componentKey == newItem.componentKey

        override fun areContentsTheSame(oldItem: AppInfo, newItem: AppInfo): Boolean =
            oldItem == newItem
    }
}
