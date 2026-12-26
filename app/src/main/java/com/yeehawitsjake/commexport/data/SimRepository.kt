package com.yeehawitsjake.commexport.data

import android.annotation.SuppressLint
import android.content.Context
import android.telephony.SubscriptionManager
import com.yeehawitsjake.commexport.model.SimInfo

/**
 * Resolves subscription ids to human-readable SIM info. Requires READ_PHONE_STATE;
 * if that permission is not granted the map is simply empty and callers degrade
 * gracefully (showing the raw subscription id instead).
 */
class SimRepository(private val context: Context) {

    @SuppressLint("MissingPermission")
    fun load(): Map<Int, SimInfo> {
        val sm = context.getSystemService(SubscriptionManager::class.java) ?: return emptyMap()
        return try {
            val list = sm.activeSubscriptionInfoList ?: return emptyMap()
            list.associate { info ->
                val number = try {
                    @Suppress("DEPRECATION")
                    info.number?.takeIf { it.isNotBlank() }
                } catch (_: Throwable) {
                    null
                }
                info.subscriptionId to SimInfo(
                    subscriptionId = info.subscriptionId,
                    slotIndex = info.simSlotIndex,
                    carrierName = info.carrierName?.toString(),
                    displayName = info.displayName?.toString(),
                    number = number,
                )
            }
        } catch (_: SecurityException) {
            emptyMap()
        } catch (_: Throwable) {
            emptyMap()
        }
    }
}
