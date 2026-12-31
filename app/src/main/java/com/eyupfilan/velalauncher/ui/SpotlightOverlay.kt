package com.eyupfilan.velalauncher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.eyupfilan.velalauncher.R
import com.eyupfilan.velalauncher.data.AppInfo
import com.eyupfilan.velalauncher.data.TurkishIndex

/**
 * Minimal frosted Spotlight Command Palette — anchored in the ergonomic thumb zone
 * right above the keyboard. Features:
 *   - Turkish-aware fuzzy app search
 *   - Instant built-in calculator (tap result to copy)
 *   - Filter chips: Tümü / Odak / Gizli
 */
class SpotlightOverlay(
    context: Context,
    private val onAppClick: (AppInfo) -> Unit,
    private val onAppLongClick: (View, AppInfo) -> Unit,
    private val onLoadIcon: (AppInfo, Int, (Bitmap?) -> Unit) -> Unit,
    private val onVisibilityChanged: (Boolean) -> Unit
) : FrameLayout(context) {

    enum class FilterMode { ALL, FOCAL, HIDDEN }

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * density).toInt()

    private var allApps: List<AppInfo> = emptyList()
    private var currentMatches: List<AppInfo> = emptyList()
    private var filterMode: FilterMode = FilterMode.ALL
    private var palette: VelaPalette? = null
    private var isOpen = false

    private val sheetCard: LinearLayout
    private val searchInput: EditText
    private val calcCard: LinearLayout
    private val calcValueText: TextView
    private val emptyText: TextView
    private val recyclerView: RecyclerView
    private val adapter: SpotlightAdapter
    private val chipAll: TextView
    private val chipFocal: TextView
    private val chipHidden: TextView

    private var lastCalcResult: String? = null
    private var topInset = 0
    private var bottomInset = 0

    init {
        visibility = View.GONE
        isClickable = true
        isFocusable = true
        setOnClickListener { close() }

        sheetCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        }

        // Top row: filter chips + close icon
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10f))
        }

        chipAll = buildChip(context.getString(R.string.chip_all)) { setFilterMode(FilterMode.ALL) }
        chipFocal = buildChip(context.getString(R.string.chip_focal)) { setFilterMode(FilterMode.FOCAL) }
        chipHidden = buildChip(context.getString(R.string.chip_hidden)) { setFilterMode(FilterMode.HIDDEN) }

        headerRow.addView(chipAll)
        headerRow.addView(chipFocal, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(6f) })
        headerRow.addView(chipHidden, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(6f) })

        headerRow.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))

        val closeBtn = ImageView(context).apply {
            setImageResource(R.drawable.ic_close)
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            alpha = 0.85f
            setOnClickListener { close() }
        }
        headerRow.addView(closeBtn, LinearLayout.LayoutParams(dp(34f), dp(34f)))
        sheetCard.addView(headerRow)

        // Instant calculator card (shown dynamically when input is math)
        calcCard = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
            setOnClickListener { v ->
                val res = lastCalcResult ?: return@setOnClickListener
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Vela", res))
                Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
            }
        }
        val calcHint = TextView(context).apply {
            text = "="
            textSize = 20f
            setTextColor(Color.argb(190, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(10f) }
        }
        calcValueText = TextView(context).apply {
            textSize = 22f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val copyLabel = TextView(context).apply {
            text = "KOPYALA"
            textSize = 10f
            letterSpacing = 0.08f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.argb(180, 255, 255, 255))
        }
        calcCard.addView(calcHint)
        calcCard.addView(calcValueText)
        calcCard.addView(copyLabel)
        sheetCard.addView(calcCard)

        // Results list
        adapter = SpotlightAdapter(
            onAppClick = { app ->
                close(hideImmediately = true)
                onAppClick(app)
            },
            onAppLongClick = onAppLongClick,
            onLoadIcon = onLoadIcon
        )
        recyclerView = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context).apply { stackFromEnd = false }
            this.adapter = this@SpotlightOverlay.adapter
            overScrollMode = View.OVER_SCROLL_NEVER
            itemAnimator = null
            clipToPadding = false
        }
        sheetCard.addView(
            recyclerView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        emptyText = TextView(context).apply {
            text = context.getString(R.string.no_results)
            textSize = 14f
            gravity = Gravity.CENTER
            visibility = View.GONE
            setTextColor(Color.argb(150, 255, 255, 255))
            setPadding(0, dp(24f), 0, dp(24f))
        }
        sheetCard.addView(emptyText)

        // Ergonomic bottom-anchored frosted search pill (thumb friendly!)
        searchInput = EditText(context).apply {
            hint = context.getString(R.string.search_hint)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.argb(145, 255, 255, 255))
            textSize = 15.5f
            isSingleLine = true
            maxLines = 1
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(dp(18f), dp(12f), dp(18f), dp(12f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48f)
            ).apply { topMargin = dp(10f) }

            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO && currentMatches.isNotEmpty()) {
                    val top = currentMatches.first()
                    close(hideImmediately = true)
                    onAppClick(top)
                    true
                } else {
                    false
                }
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    applyFilter()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        sheetCard.addView(searchInput)

        addView(
            sheetCard,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.BOTTOM)
        )
    }

    private fun buildChip(text: String, onClick: () -> Unit): TextView = TextView(context).apply {
        this.text = text
        textSize = 12f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(dp(13f), dp(6f), dp(13f), dp(6f))
        isClickable = true
        isFocusable = true
        setOnClickListener { v ->
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onClick()
        }
    }

    fun setInsets(top: Int, bottom: Int) {
        topInset = top
        bottomInset = bottom
        setPadding(dp(14f), topInset + dp(18f), dp(14f), bottomInset + dp(12f))
    }

    fun setPalette(newPalette: VelaPalette) {
        palette = newPalette
        setBackgroundColor(newPalette.overlayBackdrop)
        sheetCard.background = GlassDrawableFactory.card(
            context,
            newPalette.glassFillStrong,
            newPalette.glassStroke,
            28f
        )
        searchInput.background = GlassDrawableFactory.card(
            context,
            Color.argb(46, 255, 255, 255),
            newPalette.glassStroke,
            24f
        )
        calcCard.background = GlassDrawableFactory.card(
            context,
            newPalette.accentSoft,
            newPalette.accent,
            18f,
            1.2f
        )
        adapter.setAccent(newPalette.accent)
        styleChips()
    }

    fun setApps(apps: List<AppInfo>) {
        allApps = apps
        if (isOpen) applyFilter()
    }

    fun isShowing(): Boolean = isOpen

    fun open(initialFilter: FilterMode = FilterMode.ALL) {
        if (isOpen) return
        isOpen = true
        filterMode = initialFilter
        styleChips()
        applyFilter()

        visibility = View.VISIBLE
        alpha = 0f
        sheetCard.translationY = dp(48f).toFloat()

        animate().alpha(1f).setDuration(190L).start()
        SpringAnimation(sheetCard, DynamicAnimation.TRANSLATION_Y, 0f).apply {
            spring = SpringForce(0f).apply {
                stiffness = 460f
                dampingRatio = 0.84f
            }
            start()
        }

        onVisibilityChanged(true)
        postDelayed({
            if (!isOpen) return@postDelayed
            searchInput.requestFocus()
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
        }, 110L)
    }

    fun close(hideImmediately: Boolean = false) {
        if (!isOpen) return
        isOpen = false
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(searchInput.windowToken, 0)
        searchInput.clearFocus()
        searchInput.text?.clear()
        onVisibilityChanged(false)

        if (hideImmediately) {
            visibility = View.GONE
            return
        }

        animate().alpha(0f).setDuration(160L).withEndAction {
            visibility = View.GONE
        }.start()
        sheetCard.animate().translationY(dp(44f).toFloat()).setDuration(160L).start()
    }

    private fun setFilterMode(mode: FilterMode) {
        filterMode = mode
        styleChips()
        applyFilter()
    }

    private fun styleChips() {
        val p = palette ?: return
        listOf(
            chipAll to FilterMode.ALL,
            chipFocal to FilterMode.FOCAL,
            chipHidden to FilterMode.HIDDEN
        ).forEach { (chip, mode) ->
            val selected = mode == filterMode
            chip.setTextColor(if (selected) Color.rgb(10, 14, 22) else p.textSecondary)
            chip.background = GlassDrawableFactory.card(
                context = context,
                fill = if (selected) p.accent else Color.argb(30, 255, 255, 255),
                stroke = if (selected) Color.TRANSPARENT else p.glassStroke,
                cornerDp = 16f
            )
        }
    }

    private fun applyFilter() {
        val raw = searchInput.text?.toString().orEmpty()
        val calc = TurkishIndex.evaluateMath(raw)
        lastCalcResult = calc
        if (calc != null) {
            calcCard.visibility = View.VISIBLE
            calcValueText.text = calc
        } else {
            calcCard.visibility = View.GONE
        }

        val foldedQuery = TurkishIndex.fold(raw.trim())
        val base = when (filterMode) {
            FilterMode.ALL -> allApps.filter { !it.isHidden }
            FilterMode.FOCAL -> allApps.filter { it.isFocal && !it.isHidden }
            FilterMode.HIDDEN -> allApps.filter { it.isHidden }
        }

        val matches = if (foldedQuery.isEmpty()) {
            base
        } else {
            base.mapNotNull { app ->
                val score = TurkishIndex.matchScore(foldedQuery, app.foldedLabel)
                if (score > 0) app to score else null
            }.sortedWith(compareByDescending<Pair<AppInfo, Int>> { it.second }.thenBy { it.first.foldedLabel })
                .map { it.first }
        }

        currentMatches = matches
        adapter.submitList(matches)
        val showEmpty = matches.isEmpty() && calc == null
        emptyText.visibility = if (showEmpty) View.VISIBLE else View.GONE
        recyclerView.visibility = if (matches.isEmpty()) View.GONE else View.VISIBLE
    }
}
