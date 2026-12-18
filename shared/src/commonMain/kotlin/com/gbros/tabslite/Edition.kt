package com.gbros.tabslite

/** Screens hide (rather than lock) what their edition can't do. */
enum class Edition {
    FULL,
    FOSS,
    ;

    val accountsAvailable: Boolean get() = this == FULL

    /** Whether Pro features are shown, locked or not. Pro needs an account. */
    val proAvailable: Boolean get() = accountsAvailable

    val errorReporting: Boolean get() = this == FULL
}
