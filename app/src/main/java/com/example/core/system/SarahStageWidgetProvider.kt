package com.example.core.system

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.ai.v2.NetworkGate

/**
 * Android Home Screen Widget providing 1-tap access to Sarah's unified hub, hands-free voice,
 * and live CameraX Vision directly from the launcher.
 */
class SarahStageWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { widgetId ->
            updateAppWidget(context, appWidgetManager, widgetId)
        }
    }

    companion object {
        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_sarah_stage)
            val statusText = if (NetworkGate.shared.isLocalOnly) {
                "0B LOCAL • Strictly On-Device"
            } else {
                "Hybrid Gemini + Local KG Ready"
            }
            views.setTextViewText(R.id.widget_status_line, statusText)

            views.setOnClickPendingIntent(
                R.id.widget_root,
                actionPendingIntent(context, 2001, MainActivity.ACTION_OPEN_HUB)
            )
            views.setOnClickPendingIntent(
                R.id.widget_voice_btn,
                actionPendingIntent(context, 2002, MainActivity.ACTION_OPEN_VOICE)
            )
            views.setOnClickPendingIntent(
                R.id.widget_camera_btn,
                actionPendingIntent(context, 2003, MainActivity.ACTION_OPEN_CAMERA)
            )
            views.setOnClickPendingIntent(
                R.id.widget_society_btn,
                actionPendingIntent(context, 2004, MainActivity.ACTION_OPEN_SOCIETY)
            )

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun actionPendingIntent(
            context: Context,
            requestCode: Int,
            actionValue: String
        ): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_SARAH_ACTION, actionValue)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
