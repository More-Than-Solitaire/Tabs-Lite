package com.gbros.tabslite.utilities

import java.security.SecureRandom

/** The generator [secureRandomBytes] reads from */
private val random = SecureRandom()

actual fun secureRandomBytes(size: Int): ByteArray = ByteArray(size).also(random::nextBytes)
