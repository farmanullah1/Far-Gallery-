package com.example

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.StrictMode
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.example.app.FarApp
import com.example.app.IncomingRoute
import com.example.app.IntentRouter
import com.example.core.common.AppLockStateHolder
import com.example.core.common.CrashLoopTracker
import com.example.core.common.ErrorLogEngine
import com.example.core.common.FarCacheManager
import com.example.core.common.IncomingMediaResolver
import com.example.core.common.IncomingResult
import com.example.core.common.LocalDiagnostics
import com.example.core.database.ErrorLogRepository
import com.example.core.database.FarDatabase
import com.example.feature.settings.FarSettings
import com.example.feature.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FarApplication : Application(), ImageLoaderFactory {
    private val appExceptionHandler = CoroutineExceptionHandler { _, e ->
        runCatching {
            LocalDiagnostics.recordEvent(this, "FG-APP-INIT", "app_scope", e.javaClass.simpleName, recordStructured = false)
            LocalDiagnostics.recordBreadcrumb(this, "app", "uncaught_coroutine", e.javaClass.simpleName)
            ErrorLogEngine.recordNonFatal(
                ctx = this,
                code = "FG-APP-INIT",
                area = "app_scope",
                detail = "uncaught_coroutine",
                throwable = e,
            )
        }
    }
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + appExceptionHandler)
    private val startMs = System.currentTimeMillis()
    @Volatile
    private var appLockEnabled: Boolean = false
    @Volatile
    private var appLockTimeoutSec: Int = 0
    private var startedActivities: Int = 0

    private fun isRobolectric(): Boolean =
        Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            val threadBuilder = StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .penaltyLog()
            if (!isRobolectric()) {
                threadBuilder.penaltyDeath()
            }
            StrictMode.setThreadPolicy(threadBuilder.build())
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectLeakedSqlLiteObjects()
                    .detectActivityLeaks()
                    .penaltyLog()
                    .build()
            )
        }
        installCrashNote()
        ErrorLogEngine.bindApplicationContext(this)
        ErrorLogEngine.onRecordHook = { ctx, record ->
            appScope.launch {
                val repo = ErrorLogRepository(ctx, FarDatabase.get(ctx).errorLogs())
                repo.record(record)
            }
        }
        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

                override fun onActivityStarted(activity: Activity) {
                    val returningFromBackground = startedActivities == 0
                    startedActivities++
                    if (returningFromBackground && !activity.isChangingConfigurations) {
                        AppLockStateHolder.onForegroundEntered(appLockEnabled, appLockTimeoutSec)
                    }
                }

                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit

                override fun onActivityStopped(activity: Activity) {
                    startedActivities = (startedActivities - 1).coerceAtLeast(0)
                    if (startedActivities == 0) {
                        AppLockStateHolder.onBackgroundEntered(activity.isChangingConfigurations)
                    }
                }

                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            }
        )
        appScope.launch {
            SettingsStore(this@FarApplication).flow
                .catch { emit(FarSettings()) }
                .collect { s ->
                    appLockEnabled = s.appLockEnabled
                    appLockTimeoutSec = s.appLockTimeoutSec
                    AppLockStateHolder.syncSettingsLoaded(s.appLockEnabled)
                }
        }
        appScope.launch {
            runCatching {
                cacheDir.listFiles { f -> f.isFile && f.name.startsWith("trim_") && f.name.endsWith(".mp4") }
                    ?.forEach { it.delete() }
            }
            runCatching {
                val configuredMb = SettingsStore(this@FarApplication).flow.first().diskCacheMb
                FarCacheManager.applyDiskCacheSize(this@FarApplication, configuredMb)
            }
            try {
                val db = FarDatabase.get(this@FarApplication)
                db.operations().markInterrupted(System.currentTimeMillis())
                ErrorLogRepository(this@FarApplication, db.errorLogs()).flushSpool()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                LocalDiagnostics.recordEvent(this@FarApplication, "FG-DB-INIT", "mark_interrupted", e.javaClass.simpleName, recordStructured = false)
                ErrorLogEngine.recordNonFatal(
                    ctx = this@FarApplication,
                    code = "FG-DB-INIT",
                    area = "mark_interrupted",
                    detail = "database startup recovery",
                    throwable = e,
                )
            }
        }
    }

    override fun newImageLoader(): ImageLoader =
        FarCacheManager.buildImageLoader(this, FarCacheManager.activeDiskCacheMb)

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        FarCacheManager.onTrimMemory(this, level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        FarCacheManager.onLowMemory(this)
    }

    /** Privacy-safe local crash note: class name, API level, startup flag. No file names, URIs, GPS, or OCR text. */
    private fun installCrashNote() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                CrashLoopTracker.recordCrash(this, e, startMs)
                LocalDiagnostics.recordBreadcrumb(this, "process", "uncaught_exception", e.javaClass.simpleName)
            }
            prev?.uncaughtException(t, e)
        }
    }
}

enum class Access { Full, Selected, None }

object Permissions {
    fun mediaPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun granted(c: Context, p: String) =
        ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED

    /** Always recompute from the system; users can change access in Settings at any time. */
    fun access(c: Context): Access = when {
        Build.VERSION.SDK_INT >= 33 &&
            (granted(c, Manifest.permission.READ_MEDIA_IMAGES) || granted(c, Manifest.permission.READ_MEDIA_VIDEO)) -> Access.Full
        Build.VERSION.SDK_INT >= 34 && granted(c, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Access.Selected
        Build.VERSION.SDK_INT < 33 && granted(c, Manifest.permission.READ_EXTERNAL_STORAGE) -> Access.Full
        else -> Access.None
    }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)
    val settings: StateFlow<FarSettings?> = store.flow
        .catch { err ->
            LocalDiagnostics.recordEvent(getApplication(), "FG-PREFS", "vm_settings", err.javaClass.simpleName)
            emit(FarSettings())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _route = MutableStateFlow<IncomingRoute>(IncomingRoute.None)
    val route: StateFlow<IncomingRoute> = _route.asStateFlow()
    private val _incoming = MutableStateFlow<IncomingResult?>(null)
    val incoming: StateFlow<IncomingResult?> = _incoming.asStateFlow()
    private val _access = MutableStateFlow(runCatching { Permissions.access(app) }.getOrDefault(Access.None))
    val access: StateFlow<Access> = _access.asStateFlow()
    private val _safeMode = MutableStateFlow(false)
    val safeMode: StateFlow<Boolean> = _safeMode.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _safeMode.value = CrashLoopTracker.isCrashLoopActive(app)
        }
    }

    fun leaveSafeMode() {
        viewModelScope.launch(Dispatchers.IO) {
            CrashLoopTracker.clearCrashLoop(getApplication())
        }
        _safeMode.value = false
    }

    fun markHealthyStart() {
        viewModelScope.launch(Dispatchers.IO) {
            CrashLoopTracker.clearCrashLoop(getApplication())
        }
    }

    fun refreshAccess() {
        _access.value = runCatching { Permissions.access(getApplication()) }.getOrDefault(Access.None)
    }

    fun update(t: (FarSettings) -> FarSettings) = viewModelScope.launch { store.update(t) }

    fun handleIntent(intent: Intent?) {
        val r = runCatching { IntentRouter.classify(intent) }
            .onFailure { err ->
                LocalDiagnostics.recordEvent(getApplication(), "FG-INTENT", "classify", err.javaClass.simpleName, recordStructured = false)
                ErrorLogEngine.recordNonFatal(
                    ctx = getApplication(),
                    code = "FG-INTENT",
                    area = "intent_classify",
                    detail = "incoming intent",
                    throwable = err,
                )
            }
            .getOrDefault(IncomingRoute.None)
        _route.value = r
        if (r is IncomingRoute.ViewOrReceive) {
            viewModelScope.launch(Dispatchers.IO) {
                _incoming.value = runCatching {
                    IncomingMediaResolver(getApplication<Application>().contentResolver).resolve(r.intent)
                }.onFailure { err ->
                    LocalDiagnostics.recordEvent(getApplication(), "FG-INCOMING", "resolve", err.javaClass.simpleName, recordStructured = false)
                    ErrorLogEngine.recordNonFatal(
                        ctx = getApplication(),
                        code = "FG-INCOMING",
                        area = "incoming_resolve",
                        detail = "incoming share",
                        throwable = err,
                    )
                }.getOrNull()
            }
        }
    }

    @Volatile
    var volumeShutterHandler: (() -> Unit)? = null

    fun consumeRoute() {
        _route.value = IncomingRoute.None
        _incoming.value = null
    }
}

class MainActivity : AppCompatActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = runCatching { installSplashScreen() }.getOrNull()
        if (splash == null) {
            setTheme(R.style.Theme_FarGallery)
        }
        super.onCreate(savedInstanceState)
        runCatching { enableEdgeToEdge() }
        splash?.setKeepOnScreenCondition { vm.settings.value == null }
        if (savedInstanceState == null) vm.handleIntent(intent)
        val startFiles = runCatching {
            intent?.component?.className?.endsWith("FilesLauncher") == true
        }.getOrDefault(false)
        setContent { FarApp(vm, activity = this, startOnFiles = startFiles) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.refreshAccess()
        vm.markHealthyStart()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val handler = vm.volumeShutterHandler
        val volEnabled = vm.settings.value?.volumeKeyShutter ?: true
        if (volEnabled && handler != null && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) && event?.repeatCount == 0) {
            handler.invoke()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
