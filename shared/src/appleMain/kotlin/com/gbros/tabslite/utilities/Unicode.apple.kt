package com.gbros.tabslite.utilities

import platform.Foundation.NSString
import platform.Foundation.decomposedStringWithCanonicalMapping
import platform.Foundation.precomposedStringWithCanonicalMapping

@Suppress("CAST_NEVER_SUCCEEDS") // Kotlin strings are NSStrings here
internal actual fun String.decomposed(): String = (this as NSString).decomposedStringWithCanonicalMapping

@Suppress("CAST_NEVER_SUCCEEDS") // Kotlin strings are NSStrings here
internal actual fun String.composed(): String = (this as NSString).precomposedStringWithCanonicalMapping
