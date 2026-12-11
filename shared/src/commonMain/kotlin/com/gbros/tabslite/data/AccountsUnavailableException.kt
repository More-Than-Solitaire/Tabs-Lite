package com.gbros.tabslite.data

/**
 * Thrown by something that needs a Tabs Lite account in an edition without accounts
 * ([com.gbros.tabslite.Edition.FOSS]). Screens hide what would cause it, so it means a bug.
 */
class AccountsUnavailableException(message: String = "Accounts aren't available in this edition") : UnsupportedOperationException(message)
