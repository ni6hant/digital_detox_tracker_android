package org.digitaldetox.domain.time

import java.time.Instant

/** Injected clock so all time logic is deterministic in tests (ARCHITECTURE §1). */
fun interface Clock {
    fun now(): Instant
}

object SystemClock : Clock {
    override fun now(): Instant = Instant.now()
}

/** Generates IDs for new rows; injectable so tests are deterministic. */
fun interface IdGenerator {
    fun newId(): String
}

object UuidIdGenerator : IdGenerator {
    override fun newId(): String = java.util.UUID.randomUUID().toString()
}
