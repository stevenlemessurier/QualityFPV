package com.HomeStudio.QualityFPV.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Runs blocking work (network calls, scraping) on the IO dispatcher and returns its result.
// If the work throws, the error is logged and null is returned so a failed scrape never crashes the app;
// cancellation is still propagated so the calling coroutine stops when its lifecycle ends.
suspend fun <T> withIoOrNull(block: () -> T): T? =
    try {
        withContext(Dispatchers.IO) { block() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
