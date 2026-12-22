package com.gbros.tabslite.data

/** Where the Tabs Lite website and its API are served; the app's tab, playlist and invite links start with it */
const val TABSLITE_ORIGIN = "https://tabslite.com"

/** Whether [link] is the website's home page, which opens the app's Home */
fun isSiteHomeLink(link: String): Boolean = link.substringBefore('#').substringBefore('?').removeSuffix("/") == TABSLITE_ORIGIN
