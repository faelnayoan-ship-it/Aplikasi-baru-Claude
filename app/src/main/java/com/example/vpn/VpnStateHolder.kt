package com.example.vpn

import com.example.data.model.PrivateDnsStatus
import com.example.data.model.ProtectionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class VpnRuntimeState(
    val status: ProtectionStatus = ProtectionStatus.OFF,
    val activeSinceMs: Long? = null,
    val activeUpstreamDns: List<String> = emptyList(),
    val privateDnsStatus: PrivateDnsStatus = PrivateDnsStatus.UNKNOWN,
    val privateDnsHost: String? = null,
    val ipv6BlockedExplicitly: Boolean = true,
    val lastError: String? = null,
    val revokedBySystemOrUser: Boolean = false,
    val dnsCacheHits: Long = 0L,
    val lastDnsLatencyMs: Long = 0L,
    val alwaysOnDetected: Boolean = false
)

object VpnStateHolder {
    private val _state = MutableStateFlow(VpnRuntimeState())
    val state: StateFlow<VpnRuntimeState> = _state.asStateFlow()

    fun setStatus(status: ProtectionStatus, error: String? = null) {
        _state.update { current ->
            val activeSince = when (status) {
                ProtectionStatus.ON -> current.activeSinceMs ?: System.currentTimeMillis()
                ProtectionStatus.OFF,
                ProtectionStatus.PERMISSION_REQUIRED,
                ProtectionStatus.CONNECTION_ERROR -> null
                ProtectionStatus.CONNECTING,
                ProtectionStatus.UPDATING_BLOCKLIST -> current.activeSinceMs
            }
            current.copy(
                status = status,
                activeSinceMs = activeSince,
                lastError = error
            )
        }
    }

    fun updateNetworkInfo(
        upstreamDns: List<String>,
        privateDnsStatus: PrivateDnsStatus,
        privateDnsHost: String?,
        ipv6Blocked: Boolean
    ) {
        _state.update {
            it.copy(
                activeUpstreamDns = upstreamDns,
                privateDnsStatus = privateDnsStatus,
                privateDnsHost = privateDnsHost,
                ipv6BlockedExplicitly = ipv6Blocked
            )
        }
    }

    fun recordDnsMetric(cacheHit: Boolean, latencyMs: Long, upstreamError: String? = null) {
        _state.update {
            it.copy(
                dnsCacheHits = if (cacheHit) it.dnsCacheHits + 1 else it.dnsCacheHits,
                lastDnsLatencyMs = latencyMs,
                status = if (upstreamError != null && it.status == ProtectionStatus.ON) {
                    ProtectionStatus.CONNECTION_ERROR
                } else if (upstreamError == null && it.status == ProtectionStatus.CONNECTION_ERROR) {
                    ProtectionStatus.ON
                } else {
                    it.status
                },
                lastError = upstreamError ?: if (it.status == ProtectionStatus.CONNECTION_ERROR) null else it.lastError
            )
        }
    }

    fun markRevoked() {
        _state.update {
            it.copy(
                status = ProtectionStatus.OFF,
                activeSinceMs = null,
                revokedBySystemOrUser = true,
                lastError = null
            )
        }
    }

    fun clearRevokedFlag() {
        _state.update { it.copy(revokedBySystemOrUser = false) }
    }
}
