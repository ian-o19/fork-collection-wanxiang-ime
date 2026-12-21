/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.FcitxEvent
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreference
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceEnum
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.input.AutoScaleTextView
import org.fcitx.fcitx5.android.input.font.FontProviders
import org.fcitx.fcitx5.android.utils.pressHighlightDrawable
import splitties.dimensions.dp

enum class CodeChoiceDisplay(override val stringRes: Int) : ManagedPreferenceEnum {
    Converted(R.string.code_choice_display_converted),
    Original(R.string.code_choice_display_original),
}

/** One key-shaped surface with four visible rows and independent vertical scrolling. */
internal class PinyinSelectorView(
    context: Context,
    theme: Theme,
    private val horizontalMargin: Int,
    private val verticalMargin: Int,
    private val symbols: List<String>,
    private val symbolsOnly: Boolean = false,
    private val onSelect: (PinyinSelectorItem) -> Unit,
) : FrameLayout(context) {
    private val prefs = ThemeManager.prefs
    private val displayPreference = AppPrefs.getInstance().codeChoices.display
    private var codeDisplay = displayPreference.getValue()
    private val displayListener = ManagedPreference.OnChangeListener<CodeChoiceDisplay> { _, value ->
        setCodeDisplay(value)
    }
    private var ink = theme.altKeyTextColor
    private var highlight = theme.keyPressHighlightColor
    private var rowHeight = context.dp(40)
    private val scrollTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scrollThumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scrollThumbWidth = context.dp(2).toFloat()
    private val minScrollThumbHeight = context.dp(18).toFloat()
    private var scrollTrackInset = scrollThumbWidth
    private var textScale = 1f
    private var items = emptyList<PinyinSelectorItem>()
    private var lastPanel: FcitxEvent.InputPanelEvent.Data? = null
    private var lastSession: Long? = null

    private val adapter = object : RecyclerView.Adapter<LabelHolder>() {
        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = LabelHolder(
            AutoScaleTextView(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight)
                gravity = Gravity.CENTER
                isSingleLine = true
                isFocusable = true
                scaleMode = AutoScaleTextView.Mode.Proportional
                fontKey = "key_main_font"
                setFontTypeFace("key_main_font")
            }
        )

        override fun onBindViewHolder(holder: LabelHolder, position: Int) {
            val item = items[position]
            holder.label.apply {
                layoutParams.height = rowHeight
                text = item.label
                setTextColor(ink)
                val defaultSize = if (symbolsOnly) 22f else 15f
                setTextSize(TypedValue.COMPLEX_UNIT_SP, FontProviders.getFontSize("key_main_font", defaultSize) * textScale)
                background = if (prefs.keyRippleEffect.getValue()) {
                    RippleDrawable(ColorStateList.valueOf(highlight), null, ColorDrawable(Color.WHITE))
                } else pressHighlightDrawable(highlight)
                setOnClickListener {
                    if (holder.bindingAdapterPosition != RecyclerView.NO_POSITION) onSelect(item)
                }
            }
        }
    }

    private val list = RecyclerView(context).apply {
        layoutManager = LinearLayoutManager(context)
        itemAnimator = null
        adapter = this@PinyinSelectorView.adapter
        isNestedScrollingEnabled = false
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                this@PinyinSelectorView.postInvalidateOnAnimation()
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                this@PinyinSelectorView.postInvalidateOnAnimation()
            }
        })
    }

    init {
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        updateTheme(theme)
    }

    private class LabelHolder(val label: AutoScaleTextView) : RecyclerView.ViewHolder(label)

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val viewport = list.height
        val contentHeight = rowHeight.toFloat() * items.size
        if (viewport <= 0 || contentHeight <= viewport || list.width < 3 * scrollThumbWidth) return

        // Draw over the list, inset from its rounded clip and the edge of the key.
        val inset = minOf(scrollTrackInset, viewport / 4f)
        val trackTop = list.top + inset
        val trackBottom = list.bottom - inset
        val trackHeight = trackBottom - trackTop
        val thumbHeight = (trackHeight * viewport / contentHeight)
            .coerceAtLeast(minScrollThumbHeight).coerceAtMost(trackHeight)
        val progress = (list.computeVerticalScrollOffset() / (contentHeight - viewport)).coerceIn(0f, 1f)
        val thumbTop = trackTop + (trackHeight - thumbHeight) * progress
        val left = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) {
            list.left + scrollThumbWidth
        } else {
            list.right - 2 * scrollThumbWidth
        }
        val right = left + scrollThumbWidth
        val corner = scrollThumbWidth / 2
        val scrolling = list.scrollState != RecyclerView.SCROLL_STATE_IDLE
        scrollTrackPaint.alpha = if (scrolling) 72 else 14
        scrollThumbPaint.alpha = if (scrolling) 144 else 16
        canvas.drawRoundRect(left, trackTop, right, trackBottom, corner, corner, scrollTrackPaint)
        canvas.drawRoundRect(left, thumbTop, right, thumbTop + thumbHeight, corner, corner, scrollThumbPaint)
    }

    fun updatePanel(panel: FcitxEvent.InputPanelEvent.Data?, inputSession: Long) {
        val choices = panel.takeUnless { symbolsOnly }
        if (lastPanel === choices && lastSession == inputSession) return
        lastPanel = choices
        lastSession = inputSession
        renderItems(inputSession)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!symbolsOnly) {
            displayPreference.registerOnChangeListener(displayListener)
            setCodeDisplay(displayPreference.getValue())
        }
    }

    override fun onDetachedFromWindow() {
        if (!symbolsOnly) displayPreference.unregisterOnChangeListener(displayListener)
        super.onDetachedFromWindow()
    }

    private fun setCodeDisplay(value: CodeChoiceDisplay) {
        if (codeDisplay == value) return
        codeDisplay = value
        lastSession?.let(::renderItems)
    }

    private fun renderItems(inputSession: Long) {
        val panel = lastPanel
        val next = pinyinSelectorItems(
            symbols,
            panel?.tabs ?: emptyArray(),
            panel?.codeChoiceInputSession,
            inputSession,
            showOriginalCodes = codeDisplay == CodeChoiceDisplay.Original,
        )
        if (items == next) return
        val resetScroll = items.size != next.size || items.indices.any { items[it].label != next[it].label } ||
            (!symbolsOnly && items.firstOrNull()?.inputSession != next.firstOrNull()?.inputSession)
        items = next
        adapter.notifyDataSetChanged()
        invalidate()
        if (resetScroll && items.isNotEmpty()) {
            list.stopScroll()
            list.scrollToPosition(0)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val height = ((h - paddingTop - paddingBottom) / 4).coerceAtLeast(1)
        if (rowHeight == height) return
        rowHeight = height
        adapter.notifyDataSetChanged()
    }

    fun setTextScale(scale: Float) {
        if (textScale == scale) return
        textScale = scale
        adapter.notifyDataSetChanged()
    }

    fun updateTheme(theme: Theme) {
        val role = if (symbolsOnly) "operator" else "code_choices"
        fun color(field: String, fallback: Int): Int =
            theme.keyRoleColors["role.$role.$field"]
                ?: theme.keyRoleColors["role.symbols.$field"] ?: fallback
        val fill = color("altKeyBackgroundColor", theme.altKeyBackgroundColor)
        val shadow = color("keyShadowColor", theme.keyShadowColor)
        ink = color("altKeyTextColor", theme.altKeyTextColor)
        highlight = theme.keyPressHighlightColor
        val radius = context.dp(prefs.keyRadius.getValue().toFloat())
        val keyBorder = prefs.keyBorder.getValue()
        val backdrop = if (keyBorder) theme.backgroundColor else theme.keyboardColor
        val face = ColorUtils.compositeColors(fill, ColorUtils.setAlphaComponent(backdrop, 255))
        val preferred = ColorUtils.setAlphaComponent(ink, 255)
        val keyText = ColorUtils.setAlphaComponent(theme.keyTextColor, 255)
        val thumb = when {
            ColorUtils.calculateContrast(preferred, face) >= 4.5 -> preferred
            ColorUtils.calculateContrast(keyText, face) >= 4.5 -> keyText
            ColorUtils.calculateContrast(Color.BLACK, face) >= 4.5 -> Color.BLACK
            else -> Color.WHITE
        }
        scrollThumbPaint.color = thumb
        scrollTrackPaint.color = ColorUtils.blendARGB(face, thumb, 0.22f)
        scrollTrackInset = maxOf(radius, scrollThumbWidth)
        val depth = context.dp(1)
        background = when {
            !keyBorder -> insetRadiusDrawable(horizontalMargin, verticalMargin, radius, fill)
            prefs.keyBorderStroke.getValue() ->
                borderedKeyBackgroundDrawable(fill, shadow, radius, depth, horizontalMargin, verticalMargin)
            else -> shadowedKeyBackgroundDrawable(fill, shadow, radius, depth, horizontalMargin, verticalMargin)
        }
        val horizontalInset = if (symbolsOnly) horizontalMargin else horizontalMargin + context.dp(2)
        setPadding(horizontalInset, verticalMargin, horizontalInset, verticalMargin)
        list.background = radiusDrawable(radius, Color.TRANSPARENT)
        list.clipToOutline = true
        adapter.notifyDataSetChanged()
        invalidate()
    }
}
