package dev.kevinhakizimana.installscope

import android.app.*
import android.content.*
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

class MainActivity : ComponentActivity() {
    private var selected by mutableStateOf<Uri?>(null)
    private var report by mutableStateOf("Choisissez un APK, XAPK ou APKS.")
    private var busy by mutableStateOf(false)
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { selected = it; report = "Fichier sélectionné : ${displayName(it)}" }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        InstallEvents.report = { runOnUiThread { report = it; busy = false } }
        setContent {
            MaterialTheme {
                Screen(selected?.let(::displayName), report, busy,
                    { picker.launch(arrayOf("*/*")) },
                    { selected?.let(::install) }, ::openSettings)
            }
        }
    }

    private fun displayName(uri: Uri): String = contentResolver.query(uri, null, null, null, null)?.use { c ->
        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (c.moveToFirst() && i >= 0) c.getString(i) else uri.lastPathSegment
    } ?: uri.lastPathSegment ?: "Fichier"

    private fun openSettings() {
        if (Build.VERSION.SDK_INT >= 26) startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
    }

    private fun install(uri: Uri) {
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            report = "Autorisez InstallScope à installer des applications dans les paramètres Android, puis réessayez."
            openSettings(); return
        }
        busy = true; report = "Analyse de l’archive…"
        val name = displayName(uri)
        lifecycleScope.launch {
            try {
                val archive = withContext(Dispatchers.IO) { copyToCache(uri) }
                val apks = if (name.endsWith(".apk", true)) emptyList() else withContext(Dispatchers.IO) { readApks(archive, name) }
                if (!name.endsWith(".apk", true)) require(apks.isNotEmpty()) { "Aucun APK trouvé dans ce fichier." }
                val installer = packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                if (Build.VERSION.SDK_INT >= 33) params.setPackageSource(PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE)
                val sessionId = installer.createSession(params)
                installer.openSession(sessionId).use { session ->
                    if (name.endsWith(".apk", true)) {
                        archive.inputStream().use { input -> session.openWrite("base.apk", 0, archive.length()).use { output -> input.copyTo(output); session.fsync(output) } }
                    } else {
                        ZipFile(archive).use { zip ->
                            apks.forEachIndexed { index, entry ->
                                val outputName = if (index == 0) "base.apk" else "split$index.apk"
                                zip.getInputStream(entry).use { input ->
                                    session.openWrite(outputName, 0, entry.size).use { output -> input.copyTo(output); session.fsync(output) }
                                }
                            }
                        }
                    }
                    val intent = Intent(this@MainActivity, InstallResultReceiver::class.java).setAction("$packageName.INSTALL_RESULT")
                    val pending = PendingIntent.getBroadcast(this@MainActivity, sessionId, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                    session.commit(pending.intentSender)
                }
                report = "Session envoyée à Android. En attente du résultat…"
            } catch (e: Exception) {
                report = "Échec avant installation\n${e.javaClass.simpleName}: ${e.message ?: "aucun détail"}\nVérifiez que l’archive est lisible et contient des APK valides."
                busy = false
            }
        }
    }

    private fun copyToCache(uri: Uri): File {
        val target = File(cacheDir, "package-${System.nanoTime()}.zip")
        contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use(input::copyTo) }
            ?: error("Impossible de lire le fichier choisi.")
        return target
    }

    private fun readApks(file: File, name: String): List<java.util.zip.ZipEntry> {
        require(name.endsWith(".xapk", true) || name.endsWith(".apks", true) || name.endsWith(".zip", true)) {
            "Format non pris en charge. Formats reconnus : APK, XAPK et APKS."
        }
        ZipFile(file).use { zip ->
            val all = zip.entries().asSequence().filter { !it.isDirectory && it.name.endsWith(".apk", true) }.toList()
            require(all.isNotEmpty()) { "Archive sans APK." }
            val base = all.find { it.name.substringAfterLast('/').equals("base.apk", true) }
                ?: all.find { it.name.substringAfterLast('/').startsWith("base-", true) } ?: all.first()
            return listOf(base) + all.filter { it != base }
        }
    }
}

@Composable
private fun Screen(file: String?, report: String, busy: Boolean, pick: () -> Unit, install: () -> Unit, settings: () -> Unit) {
    var show by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("InstallScope", style = MaterialTheme.typography.headlineLarge)
        Text("Installez des paquets Android et lisez le résultat détaillé fourni par le système.")
        Button(onClick = pick, modifier = Modifier.fillMaxWidth()) { Text("Choisir un fichier") }
        Text(file ?: "Aucun fichier sélectionné")
        Button(onClick = install, enabled = file != null && !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Installation…" else "Analyser et installer") }
        OutlinedButton(onClick = { show = true }, modifier = Modifier.fillMaxWidth()) { Text("Autoriser les installations") }
        Text("Résultat", style = MaterialTheme.typography.titleLarge)
        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) { Text(report, Modifier.padding(16.dp)) }
        Text("Android garde le contrôle de l’installation. InstallScope affiche le code et le message renvoyés par PackageInstaller.", style = MaterialTheme.typography.bodySmall)
        if (show) AlertDialog(onDismissRequest = { show = false }, title = { Text("Autorisation Android") },
            text = { Text("L’autorisation d’installer des applications doit être accordée dans les paramètres système.") },
            confirmButton = { TextButton(onClick = { show = false; settings() }) { Text("Ouvrir les paramètres") } })
    }
}

object InstallEvents { var report: ((String) -> Unit)? = null }

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val other = intent.getStringExtra(PackageInstaller.EXTRA_OTHER_PACKAGE_NAME)
        val detail = when (status) {
            PackageInstaller.STATUS_SUCCESS -> "Installation terminée avec succès."
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (confirm != null) context.startActivity(confirm)
                "Android attend votre confirmation sur l’écran système."
            }
            PackageInstaller.STATUS_FAILURE_CONFLICT -> "Conflit de package ou certificat. ${other?.let { "Package concerné : $it. " } ?: ""}$message"
            PackageInstaller.STATUS_FAILURE_STORAGE -> "Stockage insuffisant ou indisponible. $message"
            PackageInstaller.STATUS_FAILURE_INVALID -> "APK invalide, corrompu, signatures incohérentes ou splits incompatibles. $message"
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Incompatible avec cet appareil ou sa version Android. $message"
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "Installation bloquée par Android, l’administrateur ou la politique de l’appareil. $message"
            PackageInstaller.STATUS_FAILURE_ABORTED -> "Installation annulée. $message"
            else -> "Échec Android (code $status). $message"
        }
        InstallEvents.report?.invoke("Résultat d’installation\n$status — $detail\nMessage système : ${message.ifBlank { "(aucun)" }}")
    }
}
