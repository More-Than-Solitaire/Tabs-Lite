package com.gbros.tabslite.data

/**
 * The screen a system flow is shown over, such as the Google account picker ([GoogleSignIn]) or
 * the store's purchase sheet ([ProPurchases]). Opaque to shared code: the UI creates it and the
 * platform's implementation unwraps it (on Android, [com.gbros.tabslite.platform.ActivityUiHost]).
 */
interface UiHost
