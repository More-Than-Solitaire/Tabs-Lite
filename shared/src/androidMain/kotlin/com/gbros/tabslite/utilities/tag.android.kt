package com.gbros.tabslite.utilities

actual val Any.TAG: String
    get() {
        return if (!javaClass.isAnonymousClass) {
            "tabslite.${javaClass.simpleName}"
        } else {
            "tabslite.${javaClass.name}"
        }
    }
