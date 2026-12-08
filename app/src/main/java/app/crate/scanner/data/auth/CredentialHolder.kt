package app.crate.scanner.data.auth

import app.crate.scanner.data.remote.AuthHeaderProvider
import javax.inject.Inject
import javax.inject.Singleton

/** In-memory current credentials, read by the HTTP interceptor on every request. */
@Singleton
class CredentialHolder @Inject constructor() : AuthHeaderProvider {
    @Volatile var current: Credentials? = null
    override fun authorizationHeader(): String? = current?.authorizationHeader()
}
