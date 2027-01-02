package app.beansontoast.tutti.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import app.beansontoast.tutti.platform.data.TuttiStore
import app.beansontoast.tutti.platform.net.AndroidTcpConnector
import app.beansontoast.tutti.platform.net.AndroidTlsConnector
import app.beansontoast.tutti.platform.security.SecureStore
import app.beansontoast.tutti.protocol.grpc.SonyCloudPlane
import app.beansontoast.tutti.protocol.grpc.UnavailableSonyCloudPlane
import app.beansontoast.tutti.protocol.net.TcpConnector
import app.beansontoast.tutti.protocol.net.TlsConnector
import java.io.File
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ConnectorModule {
    @Binds
    abstract fun tcpConnector(impl: AndroidTcpConnector): TcpConnector

    @Binds
    abstract fun tlsConnector(impl: AndroidTlsConnector): TlsConnector

    @Binds
    abstract fun castConnector(impl: app.beansontoast.tutti.platform.net.AndroidCastConnector): app.beansontoast.tutti.protocol.cast.CastConnector
}

@Module
@InstallIn(SingletonComponent::class)
object StorageModule {
    /** files/datastore/tutti.preferences_pb: backed up, no secrets. */
    @Provides
    @Singleton
    @Named(TuttiStore.TUTTI)
    fun tuttiDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        preferencesStore { context.preferencesDataStoreFile(TuttiStore.TUTTI) }

    /** files/datastore/secure.preferences_pb: excluded from backup, values Keystore-encrypted. */
    @Provides
    @Singleton
    @Named(SecureStore.SECURE)
    fun secureDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        preferencesStore { context.preferencesDataStoreFile(SecureStore.SECURE) }

    /** The Sony-cloud envelope is undocumented: bound to "non disponible" (docs/architecture.md). */
    @Provides
    @Singleton
    fun sonyCloudPlane(): SonyCloudPlane = UnavailableSonyCloudPlane()
}

/**
 * A preferences store that starts empty rather than crash on every launch when its file is
 * corrupt (a torn write, a full disk). For the secure store that means pairing again: better
 * than an app that never opens.
 */
internal fun preferencesStore(produceFile: () -> File): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        produceFile = produceFile,
    )
