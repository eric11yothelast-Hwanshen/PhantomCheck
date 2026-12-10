package com.phantom.checker.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.phantom.checker.R
import com.phantom.checker.service.AppDatabaseHolder
import com.phantom.checker.service.CoachSyncNetwork
import com.phantom.checker.service.CoachSyncScheduler
import com.phantom.checker.util.CoachSyncStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class CoachSourceOption(
    val key: String,
    val appLabel: String,
    val conversation: String,
    val count: Int
)

class CoachSyncActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.phantom.checker.util.AppLocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            PhantomCheckTheme {
                CoachSyncScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
private fun CoachSyncScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    var baseUrl by remember { mutableStateOf(CoachSyncStore.baseUrl(appContext)) }
    var pairCode by remember { mutableStateOf("") }
    var connected by remember { mutableStateOf(CoachSyncStore.accessToken(appContext).isNotBlank()) }
    var enabled by remember { mutableStateOf(CoachSyncStore.isEnabled(appContext)) }
    var status by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>().apply { addAll(CoachSyncStore.selectedSources(appContext)) } }
    val sources = remember { mutableStateListOf<CoachSourceOption>() }

    suspend fun refreshSources() {
        val loaded = withContext(Dispatchers.IO) {
            val dao = AppDatabaseHolder.db(appContext).messageDao()
            val apps = dao.groupByApp()
            buildList {
                apps.forEach { app ->
                    dao.groupByConversation(app.packageName).forEach { conversation ->
                        if (conversation.conversationKey.isNotBlank()) {
                            add(
                                CoachSourceOption(
                                    key = CoachSyncStore.sourceKey(app.packageName, conversation.conversationKey),
                                    appLabel = app.appLabel,
                                    conversation = conversation.conversationKey,
                                    count = conversation.cnt
                                )
                            )
                        }
                    }
                }
            }
        }
        sources.clear()
        sources.addAll(loaded)
    }

    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { refreshSources() } }

    Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onBack) { Text(stringResource(R.string.coach_sync_back)) }
            Text(stringResource(R.string.coach_sync_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 14.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.coach_sync_disclosure), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text(stringResource(R.string.coach_sync_server_url)) },
            supportingText = { Text(stringResource(R.string.coach_sync_https_only)) },
            enabled = !connected,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = pairCode,
            onValueChange = { pairCode = it.filter { char -> char in '0'..'9' }.take(12) },
            label = { Text(stringResource(R.string.coach_sync_pair_code)) },
            supportingText = { Text(stringResource(R.string.coach_sync_get_code)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                enabled = !loading && !connected,
                onClick = {
                    scope.launch {
                        loading = true
                        status = ""
                        val validUrl = runCatching {
                            val parsed = android.net.Uri.parse(baseUrl.trim())
                            parsed.scheme.equals("https", true) && !parsed.host.isNullOrBlank() &&
                                parsed.query == null && parsed.fragment == null
                        }.getOrDefault(false)
                        if (!validUrl) {
                            status = appContext.getString(R.string.coach_sync_invalid_url)
                        } else if (pairCode.length != 12) {
                            status = appContext.getString(R.string.coach_sync_invalid_code)
                        } else {
                            runCatching {
                                val initialCursor = AppDatabaseHolder.db(appContext).messageDao().maxMessageId()
                                val token = CoachSyncNetwork.pair(baseUrl.trim().trimEnd('/'), pairCode, android.os.Build.MODEL.take(100))
                                try {
                                    CoachSyncStore.setConnection(appContext, baseUrl, token)
                                    connected = true
                                    enabled = false
                                    CoachSyncStore.setCursor(appContext, initialCursor)
                                    CoachSyncStore.setEnabled(appContext, true)
                                } catch (error: Exception) {
                                    if (CoachSyncStore.accessToken(appContext) != token) {
                                        runCatching { CoachSyncNetwork.unpair(baseUrl.trim().trimEnd('/'), token) }
                                    }
                                    throw error
                                }
                                enabled = true
                                pairCode = ""
                                status = appContext.getString(R.string.coach_sync_paired)
                                CoachSyncScheduler.enqueue(appContext)
                            }.onFailure { status = appContext.getString(R.string.coach_sync_pair_failed) }
                        }
                        loading = false
                    }
                }
            ) { Text(stringResource(R.string.coach_sync_pair_button)) }
            if (connected) {
                OutlinedButton(enabled = !loading, onClick = {
                    scope.launch {
                        loading = true
                        CoachSyncStore.setEnabled(appContext, false)
                        CoachSyncScheduler.stop(appContext)
                        val token = CoachSyncStore.accessToken(appContext)
                        runCatching { CoachSyncNetwork.unpair(CoachSyncStore.baseUrl(appContext), token) }
                            .onSuccess {
                                CoachSyncStore.disconnect(appContext)
                                selected.clear()
                                connected = false
                                enabled = false
                                status = appContext.getString(R.string.coach_sync_disconnected)
                            }
                            .onFailure {
                                enabled = false
                                status = appContext.getString(R.string.coach_sync_unpair_failed)
                            }
                        loading = false
                    }
                }) { Text(stringResource(R.string.coach_sync_disconnect)) }
            }
        }
        if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.coach_sync_enable), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.coach_sync_enable_description), style = MaterialTheme.typography.bodySmall)
            }
            Switch(
                checked = enabled,
                enabled = connected,
                onCheckedChange = { value ->
                    enabled = value
                    CoachSyncStore.setEnabled(appContext, value)
                    if (value) {
                        scope.launch {
                            CoachSyncStore.setCursor(appContext, AppDatabaseHolder.db(appContext).messageDao().maxMessageId())
                            CoachSyncScheduler.enqueue(appContext)
                        }
                    } else CoachSyncScheduler.stop(appContext)
                }
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.coach_sync_sources), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { scope.launch { runCatching { refreshSources() } } }) {
                Text(stringResource(R.string.coach_sync_refresh))
            }
        }
        Text(stringResource(R.string.coach_sync_sources_description), style = MaterialTheme.typography.bodySmall)
        if (sources.isEmpty()) {
            Text(stringResource(R.string.coach_sync_no_sources), modifier = Modifier.padding(top = 12.dp))
            OutlinedButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }) {
                Text(stringResource(R.string.coach_sync_notification_access))
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f).padding(top = 8.dp)) {
                items(sources, key = { it.key }) { source ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Checkbox(
                            checked = source.key in selected,
                            onCheckedChange = { checked ->
                                if (checked && source.key !in selected) selected.add(source.key)
                                if (!checked) selected.remove(source.key)
                                CoachSyncStore.setSelectedSources(appContext, selected.toSet())
                                scope.launch {
                                    CoachSyncStore.setCursor(appContext, AppDatabaseHolder.db(appContext).messageDao().maxMessageId())
                                }
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(source.conversation, style = MaterialTheme.typography.bodyLarge)
                            Text(source.appLabel, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(source.count.toString(), style = MaterialTheme.typography.labelSmall)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
