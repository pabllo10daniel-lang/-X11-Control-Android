package com.pabllo.x11control

/**
 * ATTACK SHARK X11 HID report builders.
 *
 * Field layout is based on the publicly documented X11 protocol linked in README.md.
 * The app must identify model ID 0x55 before sending any of these reports.
 */
object X11Protocol {
    private val sensorCodes = intArrayOf(
        0xFFFFFF,
        1,2,3,4,5,6,8,9,10,11,12,14,15,16,17,18,19,21,22,23,
        24,25,27,28,29,30,31,32,34,35,36,37,38,39,41,42,43,44,45,47,
        48,49,50,51,52,54,55,56,57,58,59,61,62,63,64,65,67,68,69,70,
        71,72,74,75,76,77,78,79,81,82,83,84,85,87,88,89,90,91,92,94,
        95,96,97,98,99,101,102,103,104,105,107,108,109,110,111,112,114,115,116,117,
        118,119,121,122,123,124,125,127,128,129,130,131,132,134,135,136,137,138,139,141,
        142,143,144,145,147,148,149,150,151,152,154,155,156,157,158,159,161,162,163,164,
        165,167,168,169,170,171,172,174,175,176,177,178,179,181,182,183,184,185,187,188,
        189,190,191,192,194,195,196,197,198,199,201,202,203,204,205,207,208,209,210,211,
        212,214,215,216,217,218,219,221,222,223,224,225,227,228,229,230,231,232,234,235,
        118,119,121,122,123,124,125,127,128,129,130,131,132,134,135,136,137,138,139,141
    )

    fun pollingReport(hz: Int): ByteArray {
        val code = when (hz) {
            125 -> 0x08
            250 -> 0x04
            500 -> 0x02
            1000 -> 0x01
            else -> throw IllegalArgumentException("Polling rate inválido: $hz")
        }
        return byteArrayOf(0x06, 0x09, 0x01, code.toByte(), code.inv().toByte(), 0, 0, 0, 0)
    }

    fun dpiReport(
        stagesDpi: List<Int>,
        activeStage: Int,
        angleSnap: Boolean,
        rippleControl: Boolean,
        stageColors: List<IntArray>
    ): ByteArray {
        require(stagesDpi.size == 6) { "O X11 expõe seis estágios DPI." }
        require(stageColors.size == 6 && stageColors.all { it.size == 3 && it.all { c -> c in 0..255 } })
        require(activeStage in 1..6)
        val report = ByteArray(56)
        report[0] = 0x04
        report[1] = 0x38
        report[2] = 0x01
        report[3] = if (angleSnap) 1 else 0
        report[4] = if (rippleControl) 1 else 0
        var enabledMask = 0
        var highMask = 0

        for (index in 0 until 6) {
            val dpi = stagesDpi[index]
            val step = dpiToStep(dpi)
            val encoded = encodeStep(step)
            enabledMask = enabledMask or (1 shl index)
            if (step >= 221) highMask = highMask or (1 shl index)
            report[8 + index] = encoded.first.toByte()
            report[16 + index] = encoded.second.toByte()
            val color = stageColors[index]
            for (channel in 0..2) report[25 + index * 3 + channel] = color[channel].toByte()
        }
        report[5] = enabledMask.toByte()
        report[6] = highMask.toByte()
        report[7] = highMask.toByte()
        report[24] = activeStage.toByte()
        report[49] = 0x02
        putChecksum(report, 50, 3, 49)
        return report
    }

    fun lightingReport(
        mode: Int,
        speed: Int,
        brightness: Int,
        red: Int,
        green: Int,
        blue: Int,
        sleepMinutes: Int,
        deepSleepMinutes: Int,
        debounce: Int
    ): ByteArray {
        require(mode in 0..6)
        require(speed in 4..8)
        require(brightness in 1..8)
        require(listOf(red, green, blue).all { it in 0..255 })
        require(sleepMinutes in 1..60 && deepSleepMinutes in 1..60)
        require(debounce in 2..25)

        val report = ByteArray(15)
        report[0] = 0x05
        report[1] = 0x0F
        report[2] = 0x01
        report[3] = (mode shl 4).toByte()
        report[4] = ((deepSleepMinutes and 0xF0) or (9 - speed)).toByte()
        report[5] = (((deepSleepMinutes and 0x0F) shl 4) or (if (mode == 1 || mode == 5) brightness else 8)).toByte()
        report[6] = red.toByte()
        report[7] = green.toByte()
        report[8] = blue.toByte()
        report[9] = sleepMinutes.toByte()
        report[10] = debounce.toByte()
        putChecksum(report, 11, 3, 10)
        return report
    }

    fun buttonMapReport(visibleActions: List<String>): ByteArray {
        require(visibleActions.size == 5) { "Configure os cinco botões editáveis do X11." }
        val actionCodes = mapOf(
            "off" to byteArrayOf(0x01, 0, 0), "left" to byteArrayOf(0x02, 0, 0),
            "right" to byteArrayOf(0x03, 0, 0), "middle" to byteArrayOf(0x04, 0, 0),
            "back" to byteArrayOf(0x05, 0, 0), "forward" to byteArrayOf(0x06, 0, 0),
            "double_click" to byteArrayOf(0x07, 0, 0), "fire" to byteArrayOf(0x08, 0, 0),
            "scroll_up" to byteArrayOf(0x09, 0, 0), "scroll_down" to byteArrayOf(0x0A, 0, 0),
            "dpi_cycle" to byteArrayOf(0x0D, 0, 0), "dpi_up" to byteArrayOf(0x0E, 0, 0),
            "dpi_down" to byteArrayOf(0x0F, 0, 0), "media_player" to byteArrayOf(0x15, 0, 0),
            "play_pause" to byteArrayOf(0x18, 0, 0), "mute" to byteArrayOf(0x1A, 0, 0),
            "volume_up" to byteArrayOf(0x1B, 0, 0), "volume_down" to byteArrayOf(0x1C, 0, 0),
            "browser_forward" to byteArrayOf(0x20, 0, 0), "browser_back" to byteArrayOf(0x21, 0, 0),
            "browser_home" to byteArrayOf(0x25, 0, 0)
        )
        require(visibleActions.all { it in actionCodes }) { "Ação de botão não suportada." }
        require("left" in visibleActions) { "Mantenha pelo menos um botão como clique esquerdo." }
        val entries = MutableList(18) { byteArrayOf(0x01, 0, 0) }
        entries[0] = actionCodes.getValue(visibleActions[0])
        entries[1] = actionCodes.getValue(visibleActions[1])
        entries[2] = actionCodes.getValue(visibleActions[2])
        entries[5] = byteArrayOf(0x0D, 0, 0) // botão DPI físico: não editável no software original
        entries[6] = actionCodes.getValue(visibleActions[3])
        entries[7] = actionCodes.getValue(visibleActions[4])
        entries[16] = byteArrayOf(0x09, 0, 0)
        entries[17] = byteArrayOf(0x0A, 0, 0)
        val report = ByteArray(59)
        report[0] = 0x08
        report[1] = 0x3B
        report[2] = 0x01
        entries.forEachIndexed { index, entry ->
            for (offset in 0..2) report[3 + index * 3 + offset] = entry[offset]
        }
        putChecksum(report, 57, 3, 56)
        return report
    }

    data class DpiSettings(
        val stages: List<Int>,
        val activeStage: Int,
        val angleSnap: Boolean,
        val rippleControl: Boolean
    )

    data class LightingSettings(
        val mode: Int,
        val red: Int,
        val green: Int,
        val blue: Int,
        val speed: Int,
        val brightness: Int,
        val debounce: Int
    )

    fun parsePollingRate(report: ByteArray): Int? {
        if (report.size < 4 || (report[0].toInt() and 0xFF) != 0x06) return null
        return when (report[3].toInt() and 0xFF) {
            0x08 -> 125
            0x04 -> 250
            0x02 -> 500
            0x01 -> 1000
            else -> null
        }
    }

    fun parseDpiSettings(report: ByteArray): DpiSettings? {
        if (report.size < 52 || (report[0].toInt() and 0xFF) != 0x04) return null
        val enabledMask = report[5].toInt() and 0x3F
        val highMask = report[6].toInt() and 0x3F
        val stages = mutableListOf<Int>()
        for (index in 0 until 6) {
            if ((enabledMask and (1 shl index)) == 0) {
                stages += 800
                continue
            }
            val code = report[8 + index].toInt() and 0xFF
            val highFlag = report[16 + index].toInt() and 0xFF
            val isHighRange = (highMask and (1 shl index)) != 0
            val dpi = when {
                isHighRange && highFlag == 1 -> {
                    val approx = kotlin.math.round(code * 170.2 / 100.0).toInt() * 100
                    approx.coerceIn(20100, 22000)
                }
                highFlag == 1 -> {
                    val stepIndex = (201..220).firstOrNull { sensorCodes[it] == code } ?: return null
                    (stepIndex - 100) * 100
                }
                isHighRange -> {
                    val stepIndex = (121..200).firstOrNull { sensorCodes[it] == code } ?: return null
                    stepIndex * 100
                }
                code > 0 -> {
                    val stepIndex = (1..200).firstOrNull { sensorCodes[it] == code } ?: return null
                    stepIndex * 50
                }
                else -> return null
            }
            if (dpi !in 50..22000) return null
            stages += dpi
        }
        val active = report[24].toInt() and 0xFF
        if (active !in 1..6) return null
        return DpiSettings(
            stages = stages,
            activeStage = active,
            angleSnap = (report[3].toInt() and 0xFF) != 0,
            rippleControl = (report[4].toInt() and 0xFF) != 0
        )
    }

    fun parseLightingSettings(report: ByteArray): LightingSettings? {
        if (report.size < 11 || (report[0].toInt() and 0xFF) != 0x05) return null
        val mode = (report[3].toInt() and 0xF0) ushr 4
        val speed = 9 - (report[4].toInt() and 0x0F)
        val brightness = report[5].toInt() and 0x0F
        val debounce = report[10].toInt() and 0xFF
        if (mode !in 0..6 || speed !in 4..8 || brightness !in 1..8 || debounce !in 2..25) return null
        return LightingSettings(
            mode = mode,
            red = report[6].toInt() and 0xFF,
            green = report[7].toInt() and 0xFF,
            blue = report[8].toInt() and 0xFF,
            speed = speed,
            brightness = brightness,
            debounce = debounce
        )
    }

    fun parseButtonMapping(report: ByteArray): List<String>? {
        if (report.size < 59 || (report[0].toInt() and 0xFF) != 0x08) return null
        val names = mapOf(
            0x01 to "off", 0x02 to "left", 0x03 to "right", 0x04 to "middle",
            0x05 to "back", 0x06 to "forward", 0x07 to "double_click", 0x08 to "fire",
            0x09 to "scroll_up", 0x0A to "scroll_down", 0x0D to "dpi_cycle",
            0x0E to "dpi_up", 0x0F to "dpi_down", 0x18 to "play_pause",
            0x1A to "mute", 0x1B to "volume_up", 0x1C to "volume_down",
            0x20 to "browser_forward", 0x21 to "browser_back", 0x25 to "browser_home"
        )
        val slots = listOf(0, 1, 2, 6, 7)
        val actions = mutableListOf<String>()
        for (slot in slots) {
            val action = names[report[3 + slot * 3].toInt() and 0xFF] ?: return null
            actions += action
        }
        return actions.takeIf { "left" in it }
    }

    fun parseBatteryEvent(report: ByteArray): Pair<Int, Boolean>? {
        if (report.size < 5 || (report[0].toInt() and 0xFF) != 0x03 ||
            (report[1].toInt() and 0xFF) != 0x55) return null
        val eventId = report[2].toInt() and 0xFF
        if (eventId != 0x40 && eventId != 0x41) return null
        val state = report[3].toInt() and 0xFF
        val reportedPercent = report[4].toInt() and 0xFF
        // X11 battery events: 0x01 discharging, 0x02 fully charged, 0x03 charging.
        if (state !in 0x01..0x03 || reportedPercent !in 0..100) return null
        val percent = if (state == 0x02) 100 else reportedPercent
        return percent to (state == 0x03)
    }

    private fun dpiToStep(dpi: Int): Int {
        require(dpi in 50..22000) { "DPI deve estar entre 50 e 22000." }
        return if (dpi <= 10000) {
            require(dpi % 50 == 0) { "Até 10000 DPI, use intervalos de 50." }
            dpi / 50
        } else {
            require(dpi % 100 == 0) { "Acima de 10000 DPI, use intervalos de 100." }
            dpi / 100 + 100
        }
    }

    private fun encodeStep(step: Int): Pair<Int, Int> {
        return when {
            step <= 200 -> sensorCodes[step] to 0
            step <= 220 -> sensorCodes[step] to 1
            step <= 300 -> sensorCodes[step - 100] to 0
            else -> kotlin.math.round((100.0 * (step - 100)) / (42.55 * 4.0)).toInt() to 1
        }
    }

    private fun putChecksum(report: ByteArray, target: Int, start: Int, endInclusive: Int) {
        var sum = 0
        for (index in start..endInclusive) sum = (sum + (report[index].toInt() and 0xFF)) and 0xFFFF
        report[target] = (sum ushr 8).toByte()
        report[target + 1] = sum.toByte()
    }
}
