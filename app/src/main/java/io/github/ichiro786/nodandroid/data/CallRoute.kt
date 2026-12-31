package io.github.ichiro786.nodandroid.data

import android.content.Context
import android.media.*
import android.os.Build
import android.os.Handler

/** Owns communication mode, route and focus for the lifetime of one call. */
@Suppress("DEPRECATION")
internal class CallRoute(
    context: Context,
    private val main: Handler,
    private val onFocus: (Boolean) -> Unit,
    private val onEnd: () -> Unit,
    private val onRoute: (Boolean) -> Unit,
) : AudioDeviceCallback() {
    val attributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val manager = context.getSystemService(AudioManager::class.java)
    private var active = false
    private var speaker = false
    private var overrideSpeaker: Boolean? = null
    private var oldMode = AudioManager.MODE_NORMAL
    private var oldSpeaker = false
    private var sco = false
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(attributes).setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener({ change ->
            if (active) when {
                change == AudioManager.AUDIOFOCUS_LOSS || phoneCall() -> onEnd()
                change < 0 -> onFocus(false)
                else -> onFocus(true)
            }
        }, main).build()

    private fun phoneCall() = when (manager?.mode) {
        AudioManager.MODE_IN_CALL, AudioManager.MODE_RINGTONE -> true
        else -> false
    }

    // Mode also changes during transient focus loss. No READ_PHONE_STATE access needed.
    private val watchPhone = object : Runnable {
        override fun run() {
            if (!active) return
            if (phoneCall()) onEnd() else main.postDelayed(this, 750)
        }
    }

    fun acquire(): Boolean {
        val audio = manager ?: return false
        if (phoneCall()) return false
        oldMode = audio.mode
        if (Build.VERSION.SDK_INT < 31) oldSpeaker = audio.isSpeakerphoneOn
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        active = true
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        audio.registerAudioDeviceCallback(this, main)
        main.post(watchPhone)
        select()
        return true
    }

    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = select()
    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = select()

    fun toggleSpeaker() {
        overrideSpeaker = !speaker
        select()
    }

    private fun select() {
        val audio = manager ?: return
        if (!active || phoneCall()) return
        runCatching {
            val devices = if (Build.VERSION.SDK_INT >= 31) audio.availableCommunicationDevices
                else audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
            val bluetooth = devices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
            val wired = devices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE
            }
            val external = bluetooth ?: wired
            val loud = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            if (Build.VERSION.SDK_INT >= 31) {
                val target = when (overrideSpeaker) {
                    true -> devices.firstOrNull { it.type == loud }
                    false -> external ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                    null -> external ?: devices.firstOrNull { it.type == loud }
                }
                speaker = if (target != null && audio.setCommunicationDevice(target)) target.type == loud
                    else audio.communicationDevice?.type == loud
            } else {
                val useSpeaker = overrideSpeaker ?: (external == null)
                val useSco = !useSpeaker && bluetooth != null && audio.isBluetoothScoAvailableOffCall
                if (sco != useSco) {
                    if (useSco) audio.startBluetoothSco() else audio.stopBluetoothSco()
                    sco = useSco
                    audio.isBluetoothScoOn = useSco
                }
                audio.isSpeakerphoneOn = useSpeaker
                speaker = audio.isSpeakerphoneOn
            }
        }
        onRoute(speaker)
    }

    fun release() {
        val audio = manager ?: return
        if (!active) return
        active = false
        main.removeCallbacks(watchPhone)
        runCatching { audio.unregisterAudioDeviceCallback(this) }
        if (Build.VERSION.SDK_INT >= 31) runCatching { audio.clearCommunicationDevice() }
        else {
            if (sco) {
                runCatching { audio.isBluetoothScoOn = false }
                runCatching { audio.stopBluetoothSco() }
            }
            runCatching { audio.isSpeakerphoneOn = oldSpeaker }
        }
        runCatching { audio.mode = oldMode }
        runCatching { audio.abandonAudioFocusRequest(focus) }
    }
}
