package io.github.keaidang.librelocus.di

import io.github.keaidang.librelocus.data.db.AppDatabase
import io.github.keaidang.librelocus.data.motion.ConfigMotionSink
import io.github.keaidang.librelocus.data.motion.MotionController
import io.github.keaidang.librelocus.data.state.SpoofingState
import io.github.keaidang.librelocus.data.repository.LocationRepository
import io.github.keaidang.librelocus.data.repository.SettingsRepository
import io.github.keaidang.librelocus.data.repository.WifiRepository
import io.github.keaidang.librelocus.utils.ConfigManager
import io.github.keaidang.librelocus.utils.EnvironmentScanner
import io.github.keaidang.librelocus.utils.LSPosedManager
import io.github.keaidang.librelocus.utils.OpenCellIdClient
import io.github.keaidang.librelocus.utils.RootManager
import io.github.keaidang.librelocus.utils.SettingsManager
import io.github.keaidang.librelocus.utils.WigleClient
import io.github.keaidang.librelocus.data.repository.HookStatusRepository
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val coreDataModule = module {
    single { RootManager() }
    single { ConfigManager(androidContext(), get()) }
    single { LSPosedManager() }
    single { SettingsManager(androidContext()) }
    single { EnvironmentScanner(androidContext()) }

    single { WigleClient() }
    single { OpenCellIdClient() }
    single { WifiRepository(get()) }

    single { LocationRepository(get(), get(), get(), get(), get(), get()) }
    single { SettingsRepository(get()) }
    single { HookStatusRepository(get()) }
    single {
        val settings = get<SettingsManager>()
        MotionController(
            sink = ConfigMotionSink(get(), get()),
            realismParams = {
                (SpoofingState.realismLevel.takeIf { it >= 0 } ?: settings.realismLevel) to
                    (SpoofingState.speedFluctuationPct.takeIf { it >= 0 } ?: settings.speedFluctuationPct)
            }
        )
    }

    single { AppDatabase.getDatabase(androidContext()) }
    single { get<AppDatabase>().environmentDao() }
    single { get<AppDatabase>().savedRouteDao() }
}
