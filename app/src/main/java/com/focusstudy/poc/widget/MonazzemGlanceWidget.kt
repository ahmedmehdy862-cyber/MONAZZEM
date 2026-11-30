package com.focusstudy.poc.widget

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.PreferencesGlanceStateDefinition
import androidx.glance.currentState
import androidx.glance.material3.GlanceTheme
import com.focusstudy.poc.DashboardDataLoader
import com.focusstudy.poc.QuranData

/**
 * v36 Phase 4 — the single Glance widget class for all 45 registry widgets.
 *
 * One class renders every widget id ([widgetId] selects the content in
 * [GlanceWidgetContent]); each id still has its own receiver (see
 * [GlanceWidgetReceivers]) so the launcher lists all 45 in the picker.
 *
 * Content is loaded fresh from the real local stores on every render
 * ([DashboardDataLoader.load] — the same snapshot the in-app Dashboard
 * uses), so a widget never shows invented data: an empty store renders
 * the contract empty state («لا توجد بيانات بعد» + open action).
 * No avatar/photo data is ever loaded here (photo safety hard rule).
 */
class MonazzemGlanceWidget(val widgetId: String) : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = runCatching { DashboardDataLoader.load(context) }.getOrNull()
        val adhkarIndex = runCatching { QuranData.loadAdhkar(context) }.getOrNull()
        provideContent {
            val state = currentState<Preferences>()
            GlanceTheme {
                GlanceWidgetContent(
                    widgetId = widgetId,
                    snapshot = snapshot,
                    adhkarIndex = adhkarIndex,
                    state = state
                )
            }
        }
    }
}
