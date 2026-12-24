/*
 * SPDX-FileCopyrightText: The uwuAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.uwuaosp.systemui.smartspace

import android.app.smartspace.SmartspaceAction
import android.app.smartspace.SmartspaceTarget
import android.app.smartspace.SmartspaceTargetEvent
import android.app.smartspace.uitemplatedata.BaseTemplateData
import android.app.smartspace.uitemplatedata.TapAction
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Parcelable
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.android.internal.graphics.ColorUtils
import com.android.systemui.plugins.BcSmartspaceConfigPlugin
import com.android.systemui.plugins.BcSmartspaceDataPlugin
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceTargetListener
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceView
import com.android.systemui.plugins.FalsingManager
import com.android.systemui.shared.R as sharedR

/**
 * Thin Smartspace host view for SystemUI.
 *
 * Renders SmartspaceTarget.remoteViews directly (giving full UI control to
 * org.uwuaosp.intelligence and community Smartspacer), and falls back to a clean
 * icon + title + subtitle layout for standard SmartspaceTarget payloads (e.g. AiAi).
 */
class UwUSmartspaceView(
    context: Context,
    private val isLargeClock: Boolean = false,
) : LinearLayout(context), SmartspaceView, SmartspaceTargetListener {

    private var dataProvider: BcSmartspaceDataPlugin? = null
    private var falsingManager: FalsingManager? = null
    private var bgHandler: Handler? = null
    private var uiSurface: String = BcSmartspaceDataPlugin.UI_SURFACE_LOCK_SCREEN_AOD

    private var primaryTextColor: Int = Color.WHITE
    private var dozeAmount: Float = 0f
    private var targets: List<SmartspaceTarget> = emptyList()
    private var mediaTarget: SmartspaceTarget? = null
    private var isRegistered = false

    private val pager: ViewPager2
    private val dotContainer: LinearLayout
    private val adapter = CardAdapter()

    init {
        orientation = VERTICAL
        clipChildren = false
        id = sharedR.id.bc_smartspace_view
        clipToPadding = false
        layoutParams =
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )

        pager =
            ViewPager2(context).apply {
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                orientation = ViewPager2.ORIENTATION_HORIZONTAL
                offscreenPageLimit = 1
                adapter = this@UwUSmartspaceView.adapter
                registerOnPageChangeCallback(
                    object : ViewPager2.OnPageChangeCallback() {
                        override fun onPageSelected(position: Int) {
                            updateDots(position)
                        }
                    }
                )
            }

        dotContainer =
            LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                layoutParams =
                    LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(4)
                    }
                visibility = View.GONE
            }

        addView(pager)
        addView(dotContainer)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!isRegistered) {
            dataProvider?.registerListener(this)
            isRegistered = true
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (isRegistered) {
            dataProvider?.unregisterListener(this)
            isRegistered = false
        }
    }

    override fun registerDataProvider(plugin: BcSmartspaceDataPlugin) {
        if (isRegistered) {
            dataProvider?.unregisterListener(this)
            isRegistered = false
        }
        dataProvider = plugin
        if (isAttachedToWindow) {
            plugin.registerListener(this)
            isRegistered = true
        }
    }

    override fun registerConfigProvider(configProvider: BcSmartspaceConfigPlugin) {
        // Thin shell does not depend on Google-specific config flags.
    }

    override fun setPrimaryTextColor(color: Int) {
        if (primaryTextColor == color) return
        primaryTextColor = color
        refreshVisibleColors()
    }

    override fun setUiSurface(uiSurface: String) {
        this.uiSurface = uiSurface
    }

    override fun setBgHandler(bgHandler: Handler?) {
        this.bgHandler = bgHandler
    }

    override fun setDozeAmount(amount: Float) {
        if (dozeAmount == amount) return
        dozeAmount = amount
        refreshVisibleColors()
    }

    override fun setFalsingManager(falsingManager: FalsingManager?) {
        this.falsingManager = falsingManager
    }

    override fun setDnd(image: Drawable?, description: String?) {}

    override fun setNextAlarm(image: Drawable?, description: String?) {}

    override fun setMediaTarget(target: SmartspaceTarget?) {
        mediaTarget = target
        rebuildItems()
    }

    override fun getSelectedPage(): Int = pager.currentItem

    override fun getCurrentCardTopPadding(): Int = 0

    override fun setHorizontalPaddings(horizontalPadding: Int) {
        setPaddingRelative(horizontalPadding, paddingTop, horizontalPadding, paddingBottom)
    }

    override fun onSmartspaceTargetsUpdated(newTargets: List<Parcelable>) {
        targets = newTargets.filterIsInstance<SmartspaceTarget>()
        rebuildItems()
    }

    private fun rebuildItems() {
        val combined =
            buildList {
                addAll(targets)
                mediaTarget?.let { media ->
                    if (none { it.smartspaceTargetId == media.smartspaceTargetId }) {
                        add(media)
                    }
                }
            }
        adapter.submit(combined)
        visibility = if (combined.isEmpty()) View.GONE else View.VISIBLE
        rebuildDots(combined.size)
    }

    private fun currentTextColor(): Int =
        ColorUtils.blendARGB(primaryTextColor, Color.WHITE, dozeAmount)

    private fun refreshVisibleColors() {
        adapter.notifyDataSetChanged()
        updateDots(pager.currentItem)
    }

    private fun rebuildDots(count: Int) {
        dotContainer.removeAllViews()
        if (count <= 1) {
            dotContainer.visibility = View.GONE
            return
        }
        dotContainer.visibility = View.VISIBLE
        val size = dp(5)
        val gap = dp(4)
        for (i in 0 until count) {
            val dot =
                View(context).apply {
                    layoutParams =
                        LayoutParams(size, size).apply {
                            if (i > 0) marginStart = gap
                        }
                }
            dotContainer.addView(dot)
        }
        updateDots(pager.currentItem.coerceIn(0, count - 1))
    }

    private fun updateDots(selected: Int) {
        val activeColor = currentTextColor()
        val inactiveColor = ColorUtils.setAlphaComponent(activeColor, 102)
        for (i in 0 until dotContainer.childCount) {
            val bg =
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (i == selected) activeColor else inactiveColor)
                }
            dotContainer.getChildAt(i).background = bg
        }
    }

    private inner class CardAdapter : RecyclerView.Adapter<CardAdapter.Holder>() {
        private var items: List<SmartspaceTarget> = emptyList()

        fun submit(newItems: List<SmartspaceTarget>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val container =
                FrameLayout(parent.context).apply {
                    layoutParams =
                        ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                }
            return Holder(container)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val target = items[position]
            val container = holder.container
            container.removeAllViews()

            val remoteViews = target.remoteViews
            if (remoteViews != null) {
                try {
                    val inflated = remoteViews.apply(context, container)
                    tintRemoteViewHierarchy(inflated, currentTextColor(), dozeAmount)
                    container.addView(inflated)
                    return
                } catch (e: Throwable) {
                    Log.w(TAG, "Failed to inflate Smartspace RemoteViews for ${target.smartspaceTargetId}", e)
                }
            }

            container.addView(buildFallbackCard(target))
        }

        inner class Holder(val container: FrameLayout) : RecyclerView.ViewHolder(container)
    }

    private fun buildFallbackCard(target: SmartspaceTarget): View {
        val textColor = currentTextColor()
        val subtitleColor = ColorUtils.setAlphaComponent(textColor, 217)
        val template: BaseTemplateData? = target.templateData
        val headerAction: SmartspaceAction? = target.headerAction
        val baseAction: SmartspaceAction? = target.baseAction

        val titleText: CharSequence? =
            template?.primaryItem?.text?.text
                ?: headerAction?.title
                ?: baseAction?.title
        val subtitleText: CharSequence? =
            template?.subtitleItem?.text?.text
                ?: headerAction?.subtitle
                ?: baseAction?.subtitle
        val supplementalText: CharSequence? =
            template?.subtitleSupplementalItem?.text?.text

        val iconDrawable: Drawable? =
            template?.primaryItem?.icon?.icon?.loadDrawable(context)
                ?: template?.subtitleItem?.icon?.icon?.loadDrawable(context)
                ?: headerAction?.icon?.loadDrawable(context)
                ?: baseAction?.icon?.loadDrawable(context)
        val shouldTintIcon: Boolean =
            template?.primaryItem?.icon?.shouldTint()
                ?: template?.subtitleItem?.icon?.shouldTint()
                ?: false

        val root =
            LinearLayout(context).apply {
                orientation = VERTICAL
                layoutParams =
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                    )
            }

        if (!titleText.isNullOrBlank()) {
            val titleRow =
                LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                }
            if (iconDrawable != null) {
                val iconSize = dp(if (isLargeClock) 22 else 20)
                titleRow.addView(
                    ImageView(context).apply {
                        layoutParams =
                            LayoutParams(iconSize, iconSize).apply {
                                marginEnd = dp(8)
                            }
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setImageDrawable(iconDrawable)
                        if (shouldTintIcon) {
                            imageTintList = ColorStateList.valueOf(textColor)
                        }
                    }
                )
            }
            titleRow.addView(
                TextView(context).apply {
                    layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                    text = titleText
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isLargeClock) 20f else 18f)
                    typeface = headlineTypeface(context)
                    includeFontPadding = false
                    setTextColor(textColor)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    applySmartspaceShadow(this, dozeAmount)
                }
            )
            root.addView(titleRow)
        }

        val combinedSubtitle =
            when {
                !subtitleText.isNullOrBlank() && !supplementalText.isNullOrBlank() ->
                    "$subtitleText · $supplementalText"
                !subtitleText.isNullOrBlank() -> subtitleText
                !supplementalText.isNullOrBlank() -> supplementalText
                else -> null
            }

        if (!combinedSubtitle.isNullOrBlank()) {
            root.addView(
                TextView(context).apply {
                    layoutParams =
                        LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                            topMargin = dp(2)
                        }
                    text = combinedSubtitle
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    typeface = bodyTypeface(context)
                    letterSpacing = 0.01f
                    includeFontPadding = false
                    setTextColor(subtitleColor)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    applySmartspaceShadow(this, dozeAmount)
                }
            )
        }

        val tapAction: TapAction? =
            template?.primaryItem?.tapAction
                ?: template?.subtitleItem?.tapAction
        val clickAction: SmartspaceAction? = headerAction ?: baseAction

        if (tapAction != null || clickAction != null) {
            root.setOnClickListener { view ->
                if (falsingManager?.isFalseTap(FalsingManager.LOW_PENALTY) == true) return@setOnClickListener
                val notifier = dataProvider?.eventNotifier
                val starter = notifier?.intentStarter
                if (tapAction != null && starter != null) {
                    starter.startFromAction(tapAction, view, tapAction.shouldShowOnLockscreen())
                    dispatchInteraction(target, tapAction.id?.toString())
                } else if (clickAction != null && starter != null) {
                    val showOnLock = clickAction.extras?.getBoolean("show_on_lockscreen", false) == true
                    starter.startFromAction(clickAction, view, showOnLock)
                    dispatchInteraction(target, clickAction.id)
                }
            }
        }

        return root
    }

    private fun dispatchInteraction(target: SmartspaceTarget, actionId: String?) {
        val builder =
            SmartspaceTargetEvent.Builder(SmartspaceTargetEvent.EVENT_TARGET_INTERACTION)
                .setSmartspaceTarget(target)
        if (!actionId.isNullOrEmpty()) {
            builder.setSmartspaceActionId(actionId)
        }
        dataProvider?.eventNotifier?.notifySmartspaceEvent(builder.build())
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()

    companion object {
        private const val TAG = "UwUSmartspaceView"

        internal fun headlineTypeface(context: Context): Typeface {
            val family = runCatching {
                context.getString(com.android.internal.R.string.config_headlineFontFamily)
            }.getOrNull().takeUnless { it.isNullOrBlank() } ?: "sans-serif"
            return Typeface.create(family, Typeface.NORMAL)
        }

        internal fun bodyTypeface(context: Context): Typeface {
            val family = runCatching {
                context.getString(com.android.internal.R.string.config_bodyFontFamily)
            }.getOrNull().takeUnless { it.isNullOrBlank() } ?: "sans-serif"
            return Typeface.create(family, Typeface.NORMAL)
        }

        internal fun applySmartspaceShadow(textView: TextView, dozeAmount: Float) {
            val alpha = ((1f - dozeAmount) * 140).toInt().coerceIn(0, 140)
            if (alpha > 0) {
                textView.setShadowLayer(2f, 0f, 1f, Color.argb(alpha, 0, 0, 0))
            } else {
                textView.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            }
        }

        internal fun tintRemoteViewHierarchy(view: View, textColor: Int, dozeAmount: Float) {
            if (view is TextView) {
                val baseAlpha = (view.currentTextColor ushr 24) and 0xFF
                val targetAlpha = if (dozeAmount > 0.5f) 255 else baseAlpha.coerceIn(180, 255)
                view.setTextColor(ColorUtils.setAlphaComponent(textColor, targetAlpha))
                applySmartspaceShadow(view, dozeAmount)
            } else if (view is ImageView) {
                view.imageTintList = ColorStateList.valueOf(textColor)
            } else if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    tintRemoteViewHierarchy(view.getChildAt(i), textColor, dozeAmount)
                }
            }
        }
    }
}
