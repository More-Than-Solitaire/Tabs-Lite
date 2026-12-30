package com.gbros.tabslite

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain

/**
 * Replaces the main thread, whose queue nothing runs while a test blocks it. Done once and never reset: ViewModels of earlier tests still
 * use it, and changing it while they do throws. One task at a time, as on the real one, or a screen's state shows changes half made.
 */
@OptIn(ExperimentalCoroutinesApi::class)
private val replaceMainThread: Unit by lazy { Dispatchers.setMain(Dispatchers.Default.limitedParallelism(1)) }

/** Runs [test] on the main thread, where the apps make and use their ViewModels, and returns when it's done */
fun runOnMainThread(test: suspend CoroutineScope.() -> Unit) {
    replaceMainThread
    runBlocking(Dispatchers.Main, test)
}
