package com.fortlink.callrouter.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.fortlink.callrouter.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val current: String) : UpdateState
    /** progress: 0..1, ou null quando o tamanho é desconhecido. */
    data class Downloading(val version: String, val progress: Float?) : UpdateState
    data class ReadyToInstall(val version: String, val file: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

/**
 * Busca a última versão publicada nas Releases do GitHub, baixa o APK e abre o instalador.
 * Sem API do GitHub (limite de 60 consultas/hora por IP — muitos clientes atrás do mesmo IP
 * esgotariam): usa o redirecionamento de "releases/latest".
 */
class Updater(private val context: Context) {

    private val tag = "Updater"
    private val dir = File(context.cacheDir, "updates")
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    val currentVersion: String = BuildConfig.VERSION_NAME

    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    private val _available = MutableStateFlow(
        UpdatePrompt.newerVersion(currentVersion, prefs.getString(KEY_LATEST, null)),
    )

    /** Versão nova publicada no GitHub (já normalizada), ou null se o app está em dia. */
    val available: StateFlow<String?> = _available

    private val _dismissed = MutableStateFlow(prefs.getString(KEY_DISMISSED, null))

    /** Versão cujo pop-up o usuário pediu para não mostrar novamente. */
    val dismissedPopup: StateFlow<String?> = _dismissed

    /**
     * Só consulta (sem baixar) qual é a última versão publicada e guarda. Uma requisição HEAD
     * pequena; devolve a versão nova ou null. Usada ao abrir o app e pela verificação diária.
     */
    suspend fun checkLatest(): String? = withContext(Dispatchers.IO) {
        val tag = latestTag() ?: return@withContext null
        remember(tag)
        _available.value
    }

    /** Consulta de novo só se a última consulta tiver mais de [maxAgeMs] (ao abrir o app). */
    suspend fun checkIfStale(maxAgeMs: Long) {
        val last = prefs.getLong(KEY_CHECKED_AT, 0L)
        if (System.currentTimeMillis() - last < maxAgeMs) return
        runCatching { checkLatest() }.onFailure { Log.i(tag, "Sem conexão para ver atualizações") }
    }

    private fun remember(latestTag: String) {
        prefs.edit()
            .putString(KEY_LATEST, latestTag)
            .putLong(KEY_CHECKED_AT, System.currentTimeMillis())
            .apply()
        _available.value = UpdatePrompt.newerVersion(currentVersion, latestTag)
    }

    fun shouldShowPopup(): Boolean =
        UpdatePrompt.shouldShowPopup(currentVersion, _available.value, _dismissed.value)

    /** "Não mostrar novamente" marcado: esconde o pop-up só desta versão. */
    fun dismissPopup(version: String) {
        prefs.edit().putString(KEY_DISMISSED, version).apply()
        _dismissed.value = version
    }

    fun shouldNotify(): Boolean =
        UpdatePrompt.shouldNotify(currentVersion, _available.value, prefs.getString(KEY_NOTIFIED, null))

    /** Versão já avisada (por notificação ou pop-up): não notificar de novo. */
    fun markNotified(version: String) {
        prefs.edit().putString(KEY_NOTIFIED, version).apply()
    }

    /** Abrir o instalador sozinho uma vez (download recém-concluído ou volta da tela de permissão). */
    @Volatile private var autoOpen = false

    fun takeAutoOpen(): Boolean {
        val v = autoOpen
        autoOpen = false
        return v
    }

    /**
     * O usuário foi mandado à tela "instalar apps desconhecidos". Ao liberar, o Android mata o
     * processo (BUG-009); com esta marca o instalador abre sozinho quando o app voltar.
     */
    fun awaitingPermission(file: File) {
        prefs.edit().putString(KEY_WAITING, file.name).apply()
    }

    /**
     * Ao abrir o app: apaga downloads velhos/incompletos e, se houver um APK novo já baixado,
     * volta ao estado "pronto para instalar" (BUG-009). Só lê o disco se houver arquivo.
     */
    suspend fun restore() = withContext(Dispatchers.IO) {
        val current = AppVersion.parse(currentVersion) ?: return@withContext
        val names = dir.list()?.toList().orEmpty()
        UpdateFiles.toDelete(names, current).forEach { File(dir, it).delete() }
        val waiting = prefs.getString(KEY_WAITING, null)
        prefs.edit().remove(KEY_WAITING).apply()
        val name = UpdateFiles.pending(names, current) ?: return@withContext
        val file = File(dir, name)
        if (verify(file) != null) {
            file.delete()
            return@withContext
        }
        if (_state.value != UpdateState.Idle) return@withContext
        autoOpen = waiting == name
        _state.value = UpdateState.ReadyToInstall(UpdateFiles.versionOf(name).toString(), file)
    }

    /** Verifica e, havendo versão nova, já baixa e confere o APK. */
    suspend fun checkAndDownload() = withContext(Dispatchers.IO) {
        if (_state.value is UpdateState.Checking || _state.value is UpdateState.Downloading) return@withContext
        _state.value = UpdateState.Checking
        try {
            val latestTag = latestTag()
            if (latestTag == null) {
                _state.value = UpdateState.Error("Nenhuma versão publicada no GitHub ainda")
                return@withContext
            }
            remember(latestTag)
            val remote = AppVersion.parse(latestTag)
            val current = AppVersion.parse(currentVersion)
            if (remote == null || current == null) {
                _state.value = UpdateState.Error("Versão desconhecida no GitHub: $latestTag")
                return@withContext
            }
            if (remote <= current) {
                _state.value = UpdateState.UpToDate(currentVersion)
                return@withContext
            }
            val file = download(latestTag, remote.toString())
            val problem = verify(file)
            if (problem != null) {
                file.delete()
                _state.value = UpdateState.Error(problem)
                return@withContext
            }
            autoOpen = true
            _state.value = UpdateState.ReadyToInstall(remote.toString(), file)
        } catch (e: IOException) {
            Log.w(tag, "Falha ao atualizar", e)
            _state.value = UpdateState.Error("Sem conexão com o GitHub. Verifique a internet e tente de novo.")
        } catch (e: Exception) {
            Log.e(tag, "Falha ao atualizar", e)
            _state.value = UpdateState.Error("Erro ao atualizar: ${e.message}")
        }
    }

    private fun open(url: String, followRedirects: Boolean): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = followRedirects
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "RoteadorChamadas/$currentVersion")
        }

    private fun latestTag(): String? {
        val c = open(GithubReleases.LATEST_URL, followRedirects = false)
        c.requestMethod = "HEAD"
        try {
            val code = c.responseCode
            if (code !in 300..399) return null
            return GithubReleases.tagFromLocation(c.getHeaderField("Location"))
        } finally {
            c.disconnect()
        }
    }

    private fun download(releaseTag: String, version: String): File {
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() } // só guarda um download por vez
        val target = File(dir, UpdateFiles.fileName(AppVersion.parse(version)!!))
        val partial = File(dir, target.name + ".part")
        _state.value = UpdateState.Downloading(version, null)
        val c = open(GithubReleases.downloadUrl(releaseTag), followRedirects = true)
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode} ao baixar o APK")
            val total = c.contentLengthLong
            var done = 0L
            var lastPct = -1
            c.inputStream.use { input ->
                partial.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != lastPct) {
                                lastPct = pct
                                _state.value = UpdateState.Downloading(version, done.toFloat() / total)
                            }
                        }
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        if (!partial.renameTo(target)) throw IOException("Não foi possível salvar o APK")
        return target
    }

    /** Confere se o APK é deste app, mais novo e assinado com a mesma chave. Devolve o problema ou null. */
    @Suppress("DEPRECATION")
    private fun verify(file: File): String? {
        val pm = context.packageManager
        val archive = pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: return "O arquivo baixado está corrompido. Tente de novo."
        if (archive.packageName != context.packageName) return "O arquivo baixado não é deste app."
        val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        if (archive.longVersionCode <= installed.longVersionCode) {
            return "A versão publicada não é mais nova que a instalada."
        }
        val newSigners = archive.signingInfo?.apkContentsSigners?.toSet()
        val mySigners = installed.signingInfo?.apkContentsSigners?.toSet()
        if (newSigners != null && mySigners != null && newSigners != mySigners) {
            return "A nova versão foi assinada com outra chave: desinstale este app e instale o APK " +
                "baixado do GitHub manualmente (só desta vez)."
        }
        return null
    }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Tela do Android para permitir "instalar apps desconhecidos" a partir deste app. */
    fun unknownSourcesSettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    /** Abre o instalador do Android com o APK baixado. */
    fun installIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private companion object {
        const val KEY_WAITING = "waiting_permission"
        const val KEY_LATEST = "latest_tag"
        const val KEY_CHECKED_AT = "checked_at"
        const val KEY_DISMISSED = "popup_dismissed_version"
        const val KEY_NOTIFIED = "notified_version"
    }
}
