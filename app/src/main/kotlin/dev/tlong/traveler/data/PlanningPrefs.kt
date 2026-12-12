package dev.tlong.traveler.data

import java.security.MessageDigest

/** Trip IDs come from imports and need not be valid Android file names. */
internal fun planningFile(tripId: String) = "planning-" + MessageDigest.getInstance("SHA-256")
    .digest(tripId.toByteArray()).joinToString("") { "%02x".format(it) }
