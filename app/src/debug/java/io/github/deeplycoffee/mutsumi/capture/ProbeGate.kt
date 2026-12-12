package io.github.deeplycoffee.mutsumi.capture

import io.github.deeplycoffee.mutsumi.ledger.Money

internal class ProbeGate(private val source: String) {
    var connected = false

    fun read(packageName: String, message: String?): Money? {
        if (!connected || packageName != source || message == null) return null
        val value = pattern.matchEntire(message)?.groupValues?.get(1) ?: return null
        return runCatching { Money.parse(value) }.getOrNull()
    }

    private val pattern = Regex("M02 TEST PAID ([0-9]{1,9}[.][0-9]{2})")
}
