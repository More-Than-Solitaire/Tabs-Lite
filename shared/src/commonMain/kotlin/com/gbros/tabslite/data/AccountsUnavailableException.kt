package com.gbros.tabslite.data

/** Thrown by an edition without accounts (the FOSS edition) for calls that need a signed-in account. */
class AccountsUnavailableException : Exception("Accounts aren't available in this edition")
