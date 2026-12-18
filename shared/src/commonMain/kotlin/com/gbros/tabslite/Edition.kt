package com.gbros.tabslite

/** Screens hide (rather than lock) what their edition can't do. */
enum class Edition {
    FULL,
    FOSS,
    ;

    /** Whether the user can sign in to a Tabs Lite account */
    val accountsAvailable: Boolean get() = this == FULL

    /** Whether Pro features are shown, locked or not. Pro needs an account. */
    val proAvailable: Boolean get() = accountsAvailable

    /** Whether this edition sends error reports; only the full edition has Sentry */
    val errorReporting: Boolean get() = this == FULL
}
