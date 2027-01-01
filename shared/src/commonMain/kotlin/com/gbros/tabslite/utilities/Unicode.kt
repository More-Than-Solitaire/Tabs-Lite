package com.gbros.tabslite.utilities

/** This text with letters and their accents as separate characters (Unicode NFD) */
internal expect fun String.decomposed(): String

/** This text with letters and their accents as one character where there is one (Unicode NFC) */
internal expect fun String.composed(): String

/** Temporary, to time the iOS CI of a pull request that changes the shared module; removed before this is merged. */
internal fun timingOnly(): Int = 1
