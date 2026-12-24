package io.github.keaidang.librelocus.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.keaidang.librelocus.data.db.CompleteLocation
import io.github.keaidang.librelocus.data.db.EnvironmentDao
import io.github.keaidang.librelocus.data.db.LocationRecord
import io.github.keaidang.librelocus.data.model.AppState
import io.github.keaidang.librelocus.data.model.AppMapType
import io.github.keaidang.librelocus.data.model.MapEngine
import io.github.keaidang.librelocus.data.model.RootSolution
import io.github.keaidang.librelocus.vendor.VendorScheme
import io.github.keaidang.librelocus.utils.GaitTemplate
import io.github.keaidang.librelocus.data.motion.MotionController
import io.github.keaidang.librelocus.data.repository.LocationRepository
import io.github.keaidang.librelocus.data.repository.SettingsRepository
import io.github.keaidang.librelocus.data.repository.WifiRepository
import io.github.keaidang.librelocus.data.state.SpoofingState
import io.github.keaidang.librelocus.ui.screen.spoofing.SpoofingUiState
import io.github.keaidang.librelocus.utils.EnvironmentScanner
import io.github.keaidang.librelocus.utils.LSPosedManager
import io.github.keaidang.librelocus.utils.OpenCellIdClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn

sealed interface FavoriteToggleResult {
    data class Added(val name: String) : FavoriteToggleResult
    data class Removed(val name: String) : FavoriteToggleResult
    data object Failed : FavoriteToggleResult
}

class MainViewModel(
    internal val locationRepository: LocationRepository,
    internal val settingsRepository: SettingsRepository,
    internal val lsposedManager: LSPosedManager,
    internal val environmentScanner: EnvironmentScanner,
    internal val environmentDao: EnvironmentDao,
    internal val wifiRepository: WifiRepository,
    internal val opencellidClient: OpenCellIdClient,
    internal val motionController: MotionController,
    internal val context: Context
) : ViewModel() {
    internal var lastMapMoveTime = 0L
    internal var mapMoveJob: Job? = null
    internal var gaitRecordingJob: Job? = null
    internal var mockCapabilitiesJob: Job? = null
    internal var environmentUpdateJob: Job? = null

    val collectionRoutes = environmentDao.observeCollectionRoutes().distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val environmentLocations: StateFlow<List<CompleteLocation>> = environmentDao
        .observeAllCompleteLocations()
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    internal val _uiState = MutableStateFlow(
        AppState(
            mapType = try {
                AppMapType.valueOf(settingsRepository.getMapType())
            } catch (e: Exception) {
                AppMapType.NORMAL
            },
            mapEngine = try {
                MapEngine.valueOf(settingsRepository.getMapEngine())
            } catch (e: Exception) {
                MapEngine.AUTO
            },
            rootSolution = try {
                RootSolution.valueOf(settingsRepository.getRootSolution())
            } catch (e: Exception) {
                RootSolution.AUTO
            },
            vendorScheme = VendorScheme.fromId(settingsRepository.getVendorOverride()),
            debugDumpSystemServices = settingsRepository.debugDumpSystemServices,
            realismLevel = settingsRepository.realismLevel,
            speedFluctuationPct = settingsRepository.speedFluctuationPct,
            gaitTemplateCadence = GaitTemplate.decode(settingsRepository.gaitTemplate)?.cadenceSpm,
            gaitTemplateStrides = GaitTemplate.decode(settingsRepository.gaitTemplate)?.strideCount ?: 0,
            useGaitTemplate = settingsRepository.useGaitTemplate,
            keepLastMapPosition = settingsRepository.keepLastMapPosition,
            savedLocations = settingsRepository.getSavedLocations(),
            savedRoutes = emptyList(), // 将由 Room Flow 填充
            currentLanguage = settingsRepository.getLanguage(),
            isLanguageSet = settingsRepository.isLanguageSet(),
            appCoordinateSystems = settingsRepository.getAppCoordinateSystems(),
            systemHookPackages = settingsRepository.getSystemHookPackages(),
            isSystemHookGlobalMode = settingsRepository.isSystemHookGlobalMode,
            forceLocationEnabled = settingsRepository.forceLocationEnabled,
            mockWifi = settingsRepository.mockWifi,
            mockCell = settingsRepository.mockCell,
            mockBluetooth = settingsRepository.mockBluetooth,
            enableJitter = settingsRepository.enableJitter,
            restartAppsOnSpoof = settingsRepository.restartAppsOnSpoof,
            altitudeInput = settingsRepository.altitude,
            altitudeVariationM = settingsRepository.altitudeVariationM,
            satelliteCountInput = settingsRepository.satelliteCount,
            wigleToken = settingsRepository.getWigleApiToken(),
            opencellidToken = settingsRepository.getOpencellidApiToken()
        )
    )
    val uiState: StateFlow<AppState> = _uiState.asStateFlow()

    internal val _spoofingUiState =
        MutableStateFlow(SpoofingUiState())
    val spoofingUiState: StateFlow<SpoofingUiState> =
        _spoofingUiState.asStateFlow()

    internal var locationSyncJob: Job? = null
    internal var continuousScanJob: Job? = null

    init {
        initialize()
    }

    data class ClusterData(
        val center: LocationRecord,
        var count: Int,
        var hasWifi: Boolean,
        var hasBluetooth: Boolean,
        var hasCell: Boolean
    )

    internal var pinnedLocationRecordId: Long? = null

    internal val favoriteToggleMutex = kotlinx.coroutines.sync.Mutex()

    internal var lastEnvironmentRouteId: Long? = null
    internal var lastDbQueryLat: Double = 0.0
    internal var lastDbQueryLng: Double = 0.0
}
