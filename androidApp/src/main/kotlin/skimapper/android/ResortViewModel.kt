package skimapper.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import skimapper.core.LocationState
import skimapper.core.ResortLoader
import skimapper.core.ResortScreen

/** Keeps the resort loaded, and the user's position, when the phone is rotated. */
class ResortViewModel(private val loader: ResortLoader) : ViewModel() {
    var screen: ResortScreen by mutableStateOf(ResortScreen.Loading)
        private set

    /** Null until the resort has loaded. Kept only in memory, because it is private to the user. */
    var location: LocationState? by mutableStateOf(null)
        private set

    init {
        load()
    }

    fun load() {
        screen = ResortScreen.Loading
        location = null
        viewModelScope.launch {
            val loaded = loader.load()
            location = (loaded as? ResortScreen.Ready)?.location
            screen = loaded
        }
    }

    fun updateLocation(change: (LocationState) -> LocationState) {
        location = location?.let(change)
    }
}
