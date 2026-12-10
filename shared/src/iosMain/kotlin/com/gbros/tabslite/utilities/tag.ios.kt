package com.gbros.tabslite.utilities

actual val Any.TAG: String
    get() = "tabslite.${this::class.simpleName ?: this::class.qualifiedName ?: "anonymous"}"
