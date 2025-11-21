package no.nordicsemi.kotlin.ble.client.android.internal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.ranging.RangingData
import android.ranging.RangingDevice
import android.ranging.RangingManager
import android.ranging.RangingPreference
import android.ranging.RangingSession
import android.ranging.ble.cs.BleCsRangingParams
import android.ranging.raw.RawInitiatorRangingConfig
import android.ranging.raw.RawRangingDevice
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import no.nordicsemi.kotlin.ble.client.RangeEvent
import no.nordicsemi.kotlin.ble.client.RangingResult
import no.nordicsemi.kotlin.ble.client.RangingTechnology
import no.nordicsemi.kotlin.ble.client.android.Peripheral
import java.util.UUID
import java.util.concurrent.Executors

@RequiresApi(36)
internal object AndroidRangingCompat {

    fun range(
        context: Context,
        peripheral: Peripheral
    ): Flow<RangeEvent<Peripheral>> = callbackFlow {
        // Verify permissions
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("BLUETOOTH_CONNECT permission not granted")
        }
        if (ContextCompat.checkSelfPermission(context, "android.permission.RANGING") != PackageManager.PERMISSION_GRANTED) {
             throw SecurityException("RANGING permission not granted")
        }

        val manager = context.getSystemService(RangingManager::class.java) ?: run {
            close()
            return@callbackFlow
        }

        val callback = object : RangingSession.Callback {
            override fun onOpened() {
                // Session opened
            }

            override fun onOpenFailed(reason: Int) {
                close()
            }

            override fun onStarted(device: RangingDevice, technology: Int) {
                // Started
            }

            override fun onStopped(device: RangingDevice, reason: Int) {
                // Stopped
            }

            override fun onResults(device: RangingDevice, data: RangingData) {
                val distance = data.distance?.measurement
                if (distance != null) {
                    trySend(RangingResult(
                        peripheral,
                        distance.toFloat(),
                        RangingTechnology.CHANNEL_SOUNDING
                    ))
                }
            }

            override fun onClosed(reason: Int) {
                close()
            }
        }

        val executor = Executors.newSingleThreadExecutor()
        val session = manager.createRangingSession(executor, callback)

        if (session == null) {
            close()
            return@callbackFlow
        }

        val rangingDevice = RangingDevice.Builder().setUuid(UUID.randomUUID()).build()
        // BleCsRangingParams.Builder takes String (peer address)
        val csParams = BleCsRangingParams.Builder(peripheral.identifier).build()

        val rawDevice = RawRangingDevice.Builder()
            .setRangingDevice(rangingDevice)
            .setCsRangingParams(csParams)
            .build()

        val config = RawInitiatorRangingConfig.Builder()
            .addRawRangingDevice(rawDevice)
            .build()

        val preference = RangingPreference.Builder(RangingPreference.DEVICE_ROLE_INITIATOR, config).build()

        session.start(preference)

        awaitClose {
            session.stop()
            session.close()
            executor.shutdown()
        }
    }
}
