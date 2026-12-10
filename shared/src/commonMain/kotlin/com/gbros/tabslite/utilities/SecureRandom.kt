package com.gbros.tabslite.utilities

/**
 * [size] bytes from the platform's cryptographically secure random number generator, for secrets
 * like invite links
 */
expect fun secureRandomBytes(size: Int): ByteArray
