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
            report = "Autorisez APK King à installer des applications dans les paramètres Android, puis réessayez."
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
                try {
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
                } catch (e: Exception) {
                    installer.abandonSession(sessionId)
                    throw e
                } finally {
                    archive.delete()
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
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_PACKAGE_BYTES) { "Fichier trop volumineux (limite de sécurité : 1 Gio)." }
                        output.write(buffer, 0, count)
                    }
                }
            } ?: error("Impossible de lire le fichier choisi.")
            return target
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    private fun readApks(file: File, name: String): List<java.util.zip.ZipEntry> {
        require(name.endsWith(".xapk", true) || name.endsWith(".apks", true) || name.endsWith(".apkm", true) || name.endsWith(".zip", true)) {
            "Format non pris en charge. Formats reconnus : APK, XAPK, APKS et APKM."
        }
        ZipFile(file).use { zip ->
            val all = zip.entries().asSequence().filter { !it.isDirectory && it.name.endsWith(".apk", true) }.toList()
            require(all.isNotEmpty()) { "Archive sans APK." }
            require(all.size <= 100) { "Archive contenant trop de fichiers APK (maximum : 100)." }
            require(all.all { it.size in 1..MAX_PACKAGE_BYTES }) { "Archive contenant un APK vide ou trop volumineux." }
            require(all.sumOf { it.size } <= MAX_PACKAGE_BYTES) { "La taille totale des APK dépasse la limite de sécurité de 1 Gio." }
            val base = all.find { it.name.substringAfterLast('/').equals("base.apk", true) }
                ?: all.find { it.name.substringAfterLast('/').startsWith("base-", true) } ?: all.first()
            return listOf(base) + all.filter { it != base }
        }
    }
}

private const val MAX_PACKAGE_BYTES = 1024L * 1024L * 1024L

@Composable
private fun Screen(file: String?, report: String, busy: Boolean, pick: () -> Unit, install: () -> Unit, settings: () -> Unit) {
    var show by remember { mutableStateOf(false) }
    val colors = lightColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFFE85D20),
        onPrimary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
        background = androidx.compose.ui.graphics.Color(0xFFFFF9F5),
        surface = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
        surfaceVariant = androidx.compose.ui.graphics.Color(0xFFFFEBDD),
        secondary = androidx.compose.ui.graphics.Color(0xFF9A3510),
        onBackground = androidx.compose.ui.graphics.Color(0xFF251B16),
        onSurface = androidx.compose.ui.graphics.Color(0xFF251B16),
        onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF76645A)
    )
    MaterialTheme(colorScheme = colors) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 30.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("APK KING", style = MaterialTheme.typography.labelLarge, color = colors.secondary)
            TextButton(onClick = { show = true }) { Text("⚙ Paramètres") }
        }
        Text("APK King", style = MaterialTheme.typography.headlineLarge)
        Text("All APK Installer", style = MaterialTheme.typography.titleLarge, color = colors.primary)
        Text("Choisissez un fichier et consultez les détails avant l’installation.", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
        Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("INSTALLER UNE APPLICATION", style = MaterialTheme.typography.labelMedium, color = colors.secondary)
                Text(file ?: "Parcourir les fichiers", style = MaterialTheme.typography.titleMedium)
                Text("APK · XAPK · APKS · APKM", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                Button(onClick = pick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) { Text("Parcourir les fichiers") }
            }
        }
        Button(onClick = install, enabled = file != null && !busy, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
            Text(if (busy) "Installation en cours…" else "Installer", modifier = Modifier.padding(vertical = 5.dp))
        }
        OutlinedButton(onClick = { show = true }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) { Text("Gérer l’autorisation Android") }
        Text("DIAGNOSTIC", style = MaterialTheme.typography.labelLarge, color = colors.secondary)
        Surface(shape = MaterialTheme.shapes.large, color = colors.surface, modifier = Modifier.fillMaxWidth()) {
            Text(report, Modifier.padding(18.dp), style = MaterialTheme.typography.bodyMedium)
        }
        Text("Stockage limité au fichier choisi. Android vérifie les signatures, la compatibilité et demande votre confirmation.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        if (show) AlertDialog(onDismissRequest = { show = false }, title = { Text("Autorisation Android") },
            text = { Text("L’autorisation d’installer des applications doit être accordée dans les paramètres système.") },
            confirmButton = { TextButton(onClick = { show = false; settings() }) { Text("Ouvrir les paramètres") } })
    }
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
