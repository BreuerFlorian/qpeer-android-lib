package de.florian_breuer.qpeer.api

sealed class QPeerState {
    data object Stopped : QPeerState()
    data object Starting : QPeerState()
    data object Running : QPeerState()
    data object Pairing : QPeerState()
    data class Error(val cause: Throwable) : QPeerState()

    val isRunning: Boolean get() = this is Running || this is Pairing
}
