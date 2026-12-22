package com.gbros.tabslite

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore

/** [clear] ends its `viewModelScope` (and calls `onCleared`); `ViewModel`'s own `clear` isn't public. */
class ViewModelLifetime(viewModel: ViewModel) {
    /** Holds the ViewModel, so [clear] can clear it */
    private val store = ViewModelStore().apply { put(KEY, viewModel) }

    /** Ends the ViewModel's `viewModelScope` and calls its `onCleared` */
    fun clear() = store.clear()

    private companion object {
        /** The key the ViewModel is stored under in [store] */
        const val KEY = "viewModel"
    }
}
