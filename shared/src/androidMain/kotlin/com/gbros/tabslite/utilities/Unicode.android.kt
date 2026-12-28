package com.gbros.tabslite.utilities

import java.text.Normalizer

internal actual fun String.decomposed(): String = Normalizer.normalize(this, Normalizer.Form.NFD)

internal actual fun String.composed(): String = Normalizer.normalize(this, Normalizer.Form.NFC)
