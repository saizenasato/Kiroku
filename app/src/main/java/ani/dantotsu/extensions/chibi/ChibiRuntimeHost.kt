package ani.dantotsu.extensions.chibi

import android.content.Context
import android.content.Intent
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.util.Logger
import io.chibi.bridge.models.ItemType
import io.chibi.bridge.models.RuntimeState
import io.chibi.bridge.models.Source
import io.chibi.bridge.sdk.ChibiRuntime
import io.chibi.bridge.sdk.ChibiRuntimeConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * Owns the connection to the Chibi runtime host (`io.chibi.runtimehost`).
 *
 * Extensions are never loaded in this process any more: the host APK scans the
 * installed Aniyomi/Tachiyomi extension packages and executes them, and Kiroku
 * talks to it over the bridge binder. When the host is missing the extension
 * lists stay empty until it is installed, so [installHost] downloads the
 * published APK and hands it to the package installer.
 */
object ChibiRuntimeHost {

    /** Backend id used by the host for the Aniyomi/Tachiyomi extensions. */
    const val BACKEND_ID = "aniyomi"

    /** Released host version this client was built against. */
    const val HOST_VERSION = "2.0.2"

    /** GitHub releases page of the runtime host. */
    const val HOST_RELEASES_URL =
        "https://github.com/saizenasato/ChibiExtensionRuntimeBridge/releases"

    private const val HOST_APK_URL =
        "https://github.com/saizenasato/ChibiExtensionRuntimeBridge/releases/download/" +
            "v$HOST_VERSION/chibi-runtime-host-$HOST_VERSION.apk"

    private val mutex = Mutex()

    @Volatile
    private var runtime: ChibiRuntime? = null

    private val _state = MutableStateFlow(RuntimeState.UNKNOWN)
    val state: StateFlow<RuntimeState> = _state.asStateFlow()

    private val _animeSources = MutableStateFlow<List<Source>>(emptyList())
    val animeSources: StateFlow<List<Source>> = _animeSources.asStateFlow()

    private val _mangaSources = MutableStateFlow<List<Source>>(emptyList())
    val mangaSources: StateFlow<List<Source>> = _mangaSources.asStateFlow()

    /** The SDK instance for this process. One is enough; it is thread safe. */
    fun runtime(context: Context): ChibiRuntime = runtime ?: synchronized(this) {
        runtime ?: ChibiRuntime(context.applicationContext, ChibiRuntimeConfig()).also {
            runtime = it
        }
    }

    /** True when the host APK is installed on the device. */
    fun isHostInstalled(context: Context): Boolean =
        runCatching { runtime(context).installedHosts().isNotEmpty() }.getOrDefault(false)

    /** Version name of the installed host, or null when it is not installed. */
    fun installedHostVersion(context: Context): String? =
        runCatching { runtime(context).installedHosts().firstOrNull()?.versionName }.getOrNull()

    /**
     * Binds and initialises the host, then refreshes [animeSources] and
     * [mangaSources] and asks the source lists to rebuild. Safe to call more
     * than once; concurrent callers share one connection.
     */
    suspend fun connect(context: Context): RuntimeState = mutex.withLock {
        val sdk = runtime(context)
        val result = runCatching {
            sdk.connect()
            sdk.initialize()
            refreshSources(context)
            RuntimeState.READY
        }.getOrElse { error ->
            Logger.log("Chibi runtime host connect failed: ${error.message}")
            if (sdk.installedHosts().isEmpty()) RuntimeState.NOT_INSTALLED else RuntimeState.ERROR
        }
        _state.value = result
        result
    }

    /** Reloads the installed extension sources from the host. */
    suspend fun refreshSources(context: Context) = withContext(Dispatchers.IO) {
        val sdk = runtime(context)
        _animeSources.value = runCatching {
            sdk.installedSources(BACKEND_ID, ItemType.ANIME)
        }.getOrElse { error ->
            Logger.log("Chibi anime sources failed: ${error.message}")
            emptyList()
        }
        _mangaSources.value = runCatching {
            sdk.installedSources(BACKEND_ID, ItemType.MANGA)
        }.getOrElse { error ->
            Logger.log("Chibi manga sources failed: ${error.message}")
            emptyList()
        }
        AnimeSources.refresh()
        MangaSources.refresh()
    }

    /** URL of the host APK matching [HOST_VERSION]. */
    fun hostApkUrl(): String = HOST_APK_URL

    /**
     * Downloads the host APK into the cache dir (reusing a previous download)
     * and returns it, or null when the download failed.
     */
    suspend fun downloadHost(context: Context): File? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "chibi-host").apply { mkdirs() }
            val target = File(dir, "chibi-runtime-host-$HOST_VERSION.apk")
            if (target.exists() && target.length() > 1_000_000L) return@runCatching target
            val client = OkHttpClient()
            client.newCall(Request.Builder().url(HOST_APK_URL).build()).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val body = runCatching { response.body!! }.getOrNull()
                    ?: error("Empty response body")
                target.outputStream().use { out -> body.byteStream().copyTo(out) }
            }
            target
        }.getOrElse { error ->
            Logger.log("Chibi runtime host download failed: ${error.message}")
            null
        }
    }

    /**
     * Downloads the host APK and opens the system installer. Returns false when
     * the download failed; the install itself still needs the user's consent.
     */
    suspend fun installHost(context: Context): Boolean {
        val apk = downloadHost(context) ?: return false
        val intent: Intent = runtime(context).hostInstallIntent(apk)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse { error ->
            Logger.log("Chibi runtime host install intent failed: ${error.message}")
            false
        }
    }
}
