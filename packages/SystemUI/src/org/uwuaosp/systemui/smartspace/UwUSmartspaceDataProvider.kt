/*
 * SPDX-FileCopyrightText: The uwuAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.uwuaosp.systemui.smartspace

import android.app.smartspace.SmartspaceTarget
import android.app.smartspace.SmartspaceTargetEvent
import android.content.Context
import android.view.View
import com.android.systemui.plugins.BcSmartspaceDataPlugin
import com.android.systemui.plugins.BcSmartspaceDataPlugin.IntentStarter
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceEventDispatcher
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceEventNotifier
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceTargetListener
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceView
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Thin SystemUI Smartspace data provider backed by AOSP SmartspaceTarget / RemoteViews.
 * Delegates card rendering to org.uwuaosp.intelligence (or Smartspacer / AiAi) while keeping
 * SystemUI itself free of reverse-engineered Google card templates.
 */
class UwUSmartspaceDataProvider : BcSmartspaceDataPlugin {
    private val listeners = CopyOnWriteArraySet<SmartspaceTargetListener>()
    private val attachListeners = CopyOnWriteArraySet<View.OnAttachStateChangeListener>()
    private var latestTargets: List<SmartspaceTarget> = emptyList()
    private var eventDispatcher: SmartspaceEventDispatcher? = null
    private var intentStarter: IntentStarter? = null

    private val eventNotifier =
        object : SmartspaceEventNotifier {
            override fun notifySmartspaceEvent(event: SmartspaceTargetEvent) {
                eventDispatcher?.notifySmartspaceEvent(event)
            }

            override fun getIntentStarter(): IntentStarter? = intentStarter
        }

    override fun registerListener(listener: SmartspaceTargetListener) {
        listeners.add(listener)
        listener.onSmartspaceTargetsUpdated(latestTargets)
    }

    override fun unregisterListener(listener: SmartspaceTargetListener) {
        listeners.remove(listener)
    }

    override fun setEventDispatcher(eventDispatcher: SmartspaceEventDispatcher?) {
        this.eventDispatcher = eventDispatcher
    }

    override fun setIntentStarter(intentStarter: IntentStarter?) {
        this.intentStarter = intentStarter
    }

    override fun getEventNotifier(): SmartspaceEventNotifier = eventNotifier

    override fun getView(context: Context): SmartspaceView {
        return createView(context, isLargeClock = false)
    }

    override fun getLargeClockView(context: Context): SmartspaceView {
        return createView(context, isLargeClock = true)
    }

    override fun addOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) {
        attachListeners.add(listener)
    }

    override fun onTargetsAvailable(targets: List<SmartspaceTarget>) {
        latestTargets = targets.filter { it.featureType != SmartspaceTarget.FEATURE_WEATHER }
        listeners.forEach { it.onSmartspaceTargetsUpdated(latestTargets) }
    }

    private fun createView(context: Context, isLargeClock: Boolean): SmartspaceView {
        val view = UwUSmartspaceView(context, isLargeClock)
        view.registerDataProvider(this)
        attachListeners.forEach { view.addOnAttachStateChangeListener(it) }
        return view
    }
}
