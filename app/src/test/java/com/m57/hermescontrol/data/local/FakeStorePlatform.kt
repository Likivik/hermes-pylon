package com.m57.hermescontrol.data.local

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.okio.OkioStorage
import com.m57.hermescontrol.data.config.ServerStore
import com.m57.hermescontrol.data.config.ServerStoreSerializer
import com.m57.hermescontrol.data.remote.CookiePlatform
import com.m57.hermescontrol.data.remote.ServerEndpoint
import com.m57.hermescontrol.data.security.SecretStore
import kotlinx.coroutines.CoroutineScope
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File

/**
 * [AuthPlatform] whose only real part is the server store: a `DataStore` over [file], using the same
 * `OkioStorage` and serializer the Android platform uses. Secrets and cookies are no-ops — the load
 * path under test never touches them.
 *
 * Written out rather than delegating to `AndroidAuthPlatform`: that class is `internal` to `:ui`, and
 * widening production visibility for a test would be the wrong trade.
 */
class FakeStorePlatform(
    private val file: File,
) : AuthPlatform {
    override fun createServerStore(scope: CoroutineScope): ServerStore =
        ServerStore(
            DataStoreFactory.create(
                storage =
                    OkioStorage(
                        fileSystem = FileSystem.SYSTEM,
                        serializer = ServerStoreSerializer,
                        producePath = { file.toOkioPath() },
                    ),
                // No migrations: the file is already in the current shape.
                migrations = emptyList(),
            ),
            scope,
        )

    override fun createSecretStore(): SecretStore = InMemorySecrets()

    override fun initializeCookieStore(initialServerId: String) = Unit

    override val cookies: CookiePlatform =
        object : CookiePlatform {
            override fun getSessionCookie(): String? = null

            override fun setSessionCookie(
                cookie: String?,
                endpoint: ServerEndpoint,
            ) = Unit

            override fun pruneServerCache() = Unit

            override fun currentServerOrNull(): String? = null

            override fun useStore(serverId: String) = Unit
        }

    private class InMemorySecrets : SecretStore {
        private val values = mutableMapOf<String, String>()

        override fun getString(logicalKey: String): String? = values[logicalKey]

        override fun putString(
            logicalKey: String,
            value: String?,
        ) {
            if (value == null) values.remove(logicalKey) else values[logicalKey] = value
        }

        override fun deletePrefix(prefix: String) {
            values.keys.removeAll { it.startsWith(prefix) }
        }
    }
}
