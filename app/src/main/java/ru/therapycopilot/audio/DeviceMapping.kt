package ru.therapycopilot.audio

import android.media.AudioDeviceInfo
import ru.therapycopilot.domain.OutputDevice
import ru.therapycopilot.domain.OutputKind

object DeviceMapping {
    fun kindOf(type: Int): OutputKind = when (type) {
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        -> OutputKind.WIRED_HEADSET

        AudioDeviceInfo.TYPE_USB_HEADSET -> OutputKind.USB_HEADSET

        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        -> OutputKind.BLUETOOTH

        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE,
        -> OutputKind.SPEAKER

        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> OutputKind.EARPIECE

        AudioDeviceInfo.TYPE_BUS,
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_DOCK,
        -> OutputKind.CAR

        else -> OutputKind.UNKNOWN
    }

    fun labelOf(info: AudioDeviceInfo?): String {
        if (info == null) return "маршрут неизвестен"
        val name = info.productName?.toString()?.ifBlank { null } ?: "без имени"
        return "$name · ${kindLabel(kindOf(info.type))}"
    }

    fun kindLabel(kind: OutputKind): String = when (kind) {
        OutputKind.WIRED_HEADSET -> "проводная гарнитура"
        OutputKind.USB_HEADSET -> "USB-наушник"
        OutputKind.BLUETOOTH -> "Bluetooth, тип нужно подтвердить"
        OutputKind.SPEAKER -> "динамик"
        OutputKind.EARPIECE -> "разговорный динамик"
        OutputKind.CAR -> "автомобиль или внешний выход"
        OutputKind.UNKNOWN -> "неизвестный выход"
    }

    fun toOutput(info: AudioDeviceInfo): OutputDevice = OutputDevice(
        id = info.id,
        name = info.productName?.toString()?.ifBlank { "Устройство ${info.id}" } ?: "Устройство ${info.id}",
        kind = kindOf(info.type),
    )
}
