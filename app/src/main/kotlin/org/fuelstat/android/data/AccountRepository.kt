package org.fuelstat.android.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.fuelstat.core.api.User
import org.fuelstat.core.api.whoami

/** The signed-in account with plan and rights (`GET /whoami`). */
class AccountRepository(private val sessions: SessionRepository) {
    private val state = MutableStateFlow<User?>(null)
    val user: StateFlow<User?> = state.asStateFlow()

    init {
        sessions.onSignOut { state.value = null }
    }

    suspend fun refresh(): User = sessions.api().whoami().also { state.value = it }
}
