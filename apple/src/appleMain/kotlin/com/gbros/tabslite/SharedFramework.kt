package com.gbros.tabslite

/** Whether this framework is a debug one, with the sample app; Gradle links no framework for a module without any source */
@OptIn(kotlin.experimental.ExperimentalNativeApi::class)
val isDebugFramework: Boolean get() = Platform.isDebugBinary
