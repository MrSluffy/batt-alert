/*
 * Copyright 2026 John Andrew Camu
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dev.battalert.mrsluffy.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import dev.battalert.mrsluffy.data.licenses.AssetLicensesRepository
import dev.battalert.mrsluffy.data.local.db.BattAlertDatabase
import dev.battalert.mrsluffy.data.repository.DefaultBatteryRepository
import dev.battalert.mrsluffy.data.repository.DefaultDeviceRepository
import dev.battalert.mrsluffy.data.repository.DefaultEventRepository
import dev.battalert.mrsluffy.data.repository.DefaultGroupRepository
import dev.battalert.mrsluffy.data.sync.DefaultSyncScheduler
import dev.battalert.mrsluffy.domain.repository.BatteryRepository
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.domain.repository.EventRepository
import dev.battalert.mrsluffy.domain.repository.GroupRepository
import dev.battalert.mrsluffy.domain.repository.LicensesRepository
import dev.battalert.mrsluffy.domain.repository.SyncScheduler
import dev.battalert.mrsluffy.domain.sync.HybridClock
import dev.battalert.mrsluffy.service.LocalNetworkHost
import java.time.Clock
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Process-lifetime scope for work that must outlive a screen or a receiver call (e.g. goAsync). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun bindBatteryRepository(impl: DefaultBatteryRepository): BatteryRepository

    @Binds abstract fun bindDeviceRepository(impl: DefaultDeviceRepository): DeviceRepository

    @Binds abstract fun bindGroupRepository(impl: DefaultGroupRepository): GroupRepository

    @Binds abstract fun bindEventRepository(impl: DefaultEventRepository): EventRepository

    @Binds abstract fun bindSyncScheduler(impl: DefaultSyncScheduler): SyncScheduler

    @Binds abstract fun bindLicensesRepository(impl: AssetLicensesRepository): LicensesRepository

    @Multibinds abstract fun localNetworkHosts(): Set<LocalNetworkHost>
}

@Module
@InstallIn(SingletonComponent::class)
object CoreModule {
    /** Injected so time-dependent logic is testable. */
    @Provides @Singleton
    fun provideClock(): Clock = Clock.systemUTC()

    @Provides @Singleton
    fun provideHybridClock(clock: Clock): HybridClock = HybridClock(clock::millis)

    @Provides @Singleton @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides @Singleton
    fun provideDatabase(@ApplicationContext context: Context): BattAlertDatabase =
        Room.databaseBuilder(context, BattAlertDatabase::class.java, "battalert.db").build()

    @Provides @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(produceFile = { context.preferencesDataStoreFile("local_settings") })
}
