package com.gbros.tabslite

/**
 * Which edition of the app this build is. Each build is one or the other, and screens hide (rather
 * than lock) what their edition can't do.
 */
enum class Edition {
    /**
     * The Google Play and App Store build: Firebase, accounts, Tabs Lite Pro and error reports
     */
    FULL,

    /**
     * The free software build (F-Droid, GitHub Releases), with no Firebase, Google Play services,
     * store billing or Sentry. It has no accounts, so no Pro features, ratings, notes, private tabs or
     * playlist sharing; tabs are created and edited on tabslite.com, and feedback is sent by email.
     */
    FOSS,
    ;

    /**
     * Whether the user can sign in to a Tabs Lite account
     */
    val accountsAvailable: Boolean get() = this == FULL

    /**
     * Whether Tabs Lite Pro features are shown, locked or not. Pro needs an account.
     */
    val proAvailable: Boolean get() = accountsAvailable

    /**
     * Whether crashes and unexpected errors are sent to Sentry
     */
    val errorReporting: Boolean get() = this == FULL
}
