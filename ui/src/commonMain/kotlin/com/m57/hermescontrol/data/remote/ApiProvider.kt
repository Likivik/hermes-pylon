package com.m57.hermescontrol.data.remote

/**
 * Supplies the gateway API without reaching for the `GatewayConnection` object.
 *
 * Screens that need the API take this instead, so a test can hand in its own instance and no
 * module-level object is patched. The default resolves the object lazily, on first use, which
 * keeps construction free of platform initialisation.
 */
fun interface ApiProvider {
    fun api(): HermesApi
}

/** The production provider: resolves the shared connection when the call is actually made. */
val DefaultApiProvider: ApiProvider = ApiProvider { GatewayConnection.hermesApi }
