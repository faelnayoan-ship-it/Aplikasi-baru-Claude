package com.example.apps

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves the originating app UID/package for a socket flow using Android 10+
 * ConnectivityManager.getConnectionOwnerUid(). Returns null/"Unknown" if unavailable — never guesses.
 */
class AppAttributionResolver(private val context: Context) {

    data class Attribution(
        val packageName: String?,
        val appName: String
    )

    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val pm = context.packageManager
    private val uidCache = ConcurrentHashMap<Int, Attribution>()

    fun resolveOwner(
        protocol: Int,
        localAddress: InetSocketAddress,
        remoteAddress: InetSocketAddress
    ): Attribution {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || cm == null) {
            return UNKNOWN
        }
        val uid = try {
            cm.getConnectionOwnerUid(protocol, localAddress, remoteAddress)
        } catch (_: SecurityException) {
            return UNKNOWN
        } catch (_: Exception) {
            return UNKNOWN
        }
        if (uid <= 0) return UNKNOWN

        uidCache[uid]?.let { return it }

        val resolved = resolveUidMetadata(uid)
        if (uidCache.size < 512) {
            uidCache[uid] = resolved
        }
        return resolved
    }

    private fun resolveUidMetadata(uid: Int): Attribution {
        val packages = try {
            pm.getPackagesForUid(uid)
        } catch (_: Exception) {
            null
        }
        val pkg = packages?.firstOrNull() ?: return UNKNOWN
        val label = try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkg, 0)
            }
            pm.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            pkg
        }
        return Attribution(packageName = pkg, appName = label)
    }

    companion object {
        val UNKNOWN = Attribution(packageName = null, appName = "Unknown")
    }
}
