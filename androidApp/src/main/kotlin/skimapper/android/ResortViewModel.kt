package skimapper.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import skimapper.core.ResortLoader
import skimapper.core.ResortScreen

/** Keeps the resort loaded when the phone is rotated. */
class ResortViewModel(private val loader: ResortLoader) : ViewModel() {
    var screen: ResortScreen by mutableStateOf(ResortScreen.Loading)
        private set

    init {
        load()
    }

    fun load() {
        screen = ResortScreen.Loading
        viewModelScope.launch { screen = loader.load() }
    }
}
