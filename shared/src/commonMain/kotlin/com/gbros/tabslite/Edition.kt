package com.gbros.tabslite

/** Screens hide (rather than lock) what their edition can't do. */
enum class Edition {
    FULL,
    FOSS,

    /** The iOS and Apple TV apps without anything to buy: accounts and what they give for free, but no Pro, even for subscribers */
    FREE,
    ;

    /** Whether the user can sign in to a Tabs Lite account */
    val accountsAvailable: Boolean get() = this != FOSS

    /** Whether Pro features are shown, locked or not. Without it a subscriber's Pro does nothing. */
    val proAvailable: Boolean get() = this == FULL

    /** Whether this edition sends error reports; the foss edition has no Sentry */
    val errorReporting: Boolean get() = this != FOSS
}
