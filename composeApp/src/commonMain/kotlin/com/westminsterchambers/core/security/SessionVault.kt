package com.westminsterchambers.core.security

import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.serialization.json.Json

interface SessionVault {
    fun read(): String?
    fun store(value: String)
    fun clear()
}

internal class VaultSessionManager(private val vault: SessionVault) : SessionManager {
    override suspend fun saveSession(session: UserSession) = vault.store(Json.encodeToString(session))
    override suspend fun loadSession(): UserSession? = try {
        vault.read()?.let { Json.decodeFromString<UserSession>(it) }
    } catch (_: IllegalArgumentException) {
        vault.clear()
        null
    }
    override suspend fun deleteSession() = vault.clear()
}
