package com.httpcall.lights.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.httpcall.lights.HttpCallLightsApp
import com.httpcall.lights.MainActivity
import com.httpcall.lights.data.model.HttpLinkItem
import com.httpcall.lights.data.model.LightState
import com.httpcall.lights.ui.theme.HttpCallLightsTheme
import kotlinx.coroutines.launch

class LightWidgetConfigActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Default to CANCELED in case user backs out
        setResult(RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val app = application as HttpCallLightsApp

        setContent {
            HttpCallLightsTheme {
                val snapshot by app.repository.snapshot.collectAsState()
                val items = snapshot.items

                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("Scegli la luce per il widget") }
                        )
                    }
                ) { padding ->
                    if (items.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding)
                                .padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lightbulb,
                                contentDescription = null,
                                tint = Color(0xFFFFB300),
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Nessuna luce configurata",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Apri prima l'app per salvare i link diretti delle tue luci Supla.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            TextButton(onClick = {
                                startActivity(Intent(this@LightWidgetConfigActivity, MainActivity::class.java))
                                finish()
                            }) {
                                Text("Apri HttpCall Lights")
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(items, key = { it.id }) { item ->
                                val typeName = snapshot.linkTypes.firstOrNull { it.id == item.typeId }?.name ?: "Luci"
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectItemAndFinish(app, item) },
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lightbulb,
                                            contentDescription = null,
                                            tint = if (item.lastKnownState == LightState.ON) {
                                                Color(0xFFFFC107)
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = typeName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun selectItemAndFinish(app: HttpCallLightsApp, item: HttpLinkItem) {
        app.repository.bindWidget(appWidgetId, item.id)
        LightWidgetSyncCoordinator.ensureActiveSyncRunning(this)
        val appWidgetManager = AppWidgetManager.getInstance(this)
        LightSwitchWidgetProvider.renderWidget(
            context = this,
            appWidgetManager = appWidgetManager,
            appWidgetId = appWidgetId,
            item = item,
            isLoading = item.readUrl.isNotBlank()
        )

        val resultValue = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(RESULT_OK, resultValue)

        if (item.readUrl.isNotBlank()) {
            lifecycleScope.launch {
                val read = app.httpClient.readLightState(item.readUrl, item.httpMethod)
                val updated = app.repository.updateItemState(item.id, read.state, read.message)
                LightSwitchWidgetProvider.renderWidget(
                    context = this@LightWidgetConfigActivity,
                    appWidgetManager = appWidgetManager,
                    appWidgetId = appWidgetId,
                    item = updated,
                    isLoading = false
                )
                finish()
            }
        } else {
            finish()
        }
    }
}
