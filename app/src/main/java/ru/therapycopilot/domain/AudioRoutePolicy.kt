package ru.therapycopilot.domain

enum class OutputKind {
    WIRED_HEADSET,
    USB_HEADSET,
    BLUETOOTH,
    SPEAKER,
    EARPIECE,
    CAR,
    UNKNOWN,
}

data class OutputDevice(
    val id: Int,
    val name: String,
    val kind: OutputKind,
)

object AudioRoutePolicy {
    fun isAlwaysBlocked(kind: OutputKind): Boolean =
        kind == OutputKind.SPEAKER ||
            kind == OutputKind.EARPIECE ||
            kind == OutputKind.CAR

    fun needsHeadphoneConfirmation(kind: OutputKind): Boolean =
        kind == OutputKind.BLUETOOTH || kind == OutputKind.UNKNOWN

    fun canOfferAsCandidate(kind: OutputKind): Boolean = !isAlwaysBlocked(kind)

    /**
     * Голос разрешён только если устройство подтверждено как наушник,
     * проба пройдена и фактический маршрут совпадает с подтверждённым.
     */
    fun canPlayVoice(
        voiceEnabled: Boolean,
        confirmedDeviceId: Int?,
        confirmedAsHeadphone: Boolean,
        probePassedForDeviceId: Int?,
        actualRouteId: Int?,
        actualRouteKind: OutputKind?,
    ): Boolean {
        if (!voiceEnabled || !confirmedAsHeadphone) return false
        val confirmed = confirmedDeviceId ?: return false
        if (probePassedForDeviceId != confirmed) return false
        if (actualRouteId == null || actualRouteKind == null) return false
        if (isAlwaysBlocked(actualRouteKind)) return false
        return actualRouteId == confirmed
    }
}
