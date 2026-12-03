package com.syncboost.app

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager

/**
 * What the phone is playing sound through, and what honestly can be done about delay.
 * Android doesn't let an app change another app's audio or the Bluetooth codec, so this only
 * reads the connection and explains the real fixes.
 */
object AudioReport {

    enum class Kind { BLUETOOTH, WIRED, SPEAKER }

    data class Route(val kind: Kind, val name: String)

    // AudioDeviceInfo.TYPE_BLE_HEADSET (API 31); written as a number so older SDK levels compile too.
    private const val TYPE_BLE_HEADSET = 26

    fun route(context: Context): Route {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val bluetooth = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == TYPE_BLE_HEADSET
        }
        if (bluetooth != null) return Route(Kind.BLUETOOTH, nameOf(bluetooth))

        val wired = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        if (wired != null) return Route(Kind.WIRED, nameOf(wired))

        return Route(Kind.SPEAKER, "Phone speaker")
    }

    private fun nameOf(device: AudioDeviceInfo): String {
        val name = device.productName?.toString().orEmpty().trim()
        return name.ifEmpty { "Earphones" }
    }

    /** The phone's own minimum audio buffer in milliseconds, or null if it doesn't say. */
    fun phoneBufferMs(context: Context): Int? {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val frames = manager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull()
        val rate = manager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
        if (frames == null || rate == null || rate <= 0) return null
        return frames * 1000 / rate
    }

    fun hasLowLatencyAudio(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)

    fun text(context: Context, route: Route): String {
        val buffer = phoneBufferMs(context)
        val phone = buildString {
            append("Phone audio path: ")
            append(if (hasLowLatencyAudio(context)) "low-latency supported" else "standard")
            if (buffer != null) append(" ($buffer ms buffer)")
            append(". This part is fine and is not where the delay comes from.")
        }
        return when (route.kind) {
            Kind.BLUETOOTH ->
                "Connected: ${route.name} (Bluetooth)\n\n" +
                    "Bluetooth earphones add about 100 to 300 ms of delay by themselves. The phone " +
                    "has to compress the sound, send it through the air, and the earphones have to " +
                    "decode it. That is how Bluetooth works, so no app can remove it, and an app " +
                    "can't change another app's sound or the Bluetooth codec.\n\n" +
                    "What really helps:\n" +
                    "1. Wired or USB-C earphones have no delay at all.\n" +
                    "2. If your earbuds have a Game or Low latency mode, turn it on.\n" +
                    "3. In Developer options, set Bluetooth audio codec to aptX Low Latency, " +
                    "aptX or AAC if both sides support it. Avoid LDAC, it adds delay.\n" +
                    "4. Keep the phone close, away from your hand and pocket, and disconnect " +
                    "other Bluetooth devices. A weak signal makes delay and cuts worse.\n\n" +
                    phone
            Kind.WIRED ->
                "Connected: ${route.name} (wired)\n\n" +
                    "Wired earphones have no Bluetooth delay. If you still hear sound late, the " +
                    "phone or game is overloaded: use Boost & Play, keep the game guard on, " +
                    "close other apps and lower the graphics.\n\n" + phone
            Kind.SPEAKER ->
                "No earphones connected. Sound is coming from the phone speaker.\n\n" + phone
        }
    }
}
