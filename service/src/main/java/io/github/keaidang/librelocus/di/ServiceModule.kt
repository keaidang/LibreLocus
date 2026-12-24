package io.github.keaidang.librelocus.di

import io.github.keaidang.librelocus.data.repository.SpoofingServiceController
import io.github.keaidang.librelocus.service.SpoofingServiceControllerImpl
import org.koin.dsl.module

val serviceModule = module {
    single<SpoofingServiceController> { SpoofingServiceControllerImpl() }
}
