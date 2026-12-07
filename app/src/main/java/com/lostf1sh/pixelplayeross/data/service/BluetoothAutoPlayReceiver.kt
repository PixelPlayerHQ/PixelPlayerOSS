package com.lostf1sh.pixelplayeross.data.service

import android.Manifest
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.lostf1sh.pixelplayeross.data.preferences.UserPreferencesRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Starts playback when a Bluetooth audio device (headphones, speaker, car stereo) connects,
 * if the user enabled "Bluetooth auto play". The actual playback is handled by [MusicService]
 * (action [MusicService.ACTION_BLUETOOTH_AUTOPLAY]) once the audio route is ready.
 */
class BluetoothAutoPlayReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface BluetoothAutoPlayEntryPoint {
        fun userPreferencesRepository(): UserPreferencesRepository
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        val appContext = context.applicationContext
        if (!hasBluetoothConnectPermission(appContext)) return
        if (!isAudioDevice(intent)) return

        val pendingResult = goAsync()
        scope.launch {
            try {
                val prefs = EntryPointAccessors
                    .fromApplication(appContext, BluetoothAutoPlayEntryPoint::class.java)
                    .userPreferencesRepository()
                if (!prefs.bluetoothAutoPlayFlow.first()) return@launch
                startPlayback(appContext)
            } catch (throwable: Throwable) {
                Timber.tag(TAG).w(throwable, "Bluetooth autoplay failed")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun startPlayback(context: Context) {
        val serviceIntent = Intent().apply {
            component = ComponentName(context, MusicService::class.java)
            action = MusicService.ACTION_BLUETOOTH_AUTOPLAY
        }
        try {
            context.startService(serviceIntent)
        } catch (e: IllegalStateException) {
            // Background start denied: retry as a foreground service so a cold
            // MusicService can promote itself in onCreate.
            serviceIntent.putExtra(MusicService.EXTRA_FORCE_FOREGROUND_ON_START, true)
            MusicService.markPendingTemporaryForegroundStart()
            try {
                context.startForegroundService(serviceIntent)
            } catch (throwable: Throwable) {
                MusicService.unmarkPendingTemporaryForegroundStart()
                Timber.tag(TAG).w(throwable, "Bluetooth autoplay start denied")
            }
        }
    }

    private fun hasBluetoothConnectPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    @Suppress("DEPRECATION")
    private fun isAudioDevice(intent: Intent): Boolean {
        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
        return try {
            device?.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO
        } catch (_: SecurityException) {
            false
        }
    }

    private companion object {
        const val TAG = "BtAutoPlayReceiver"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
