package skimapper.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import skimapper.core.ResortLoader
import skimapper.core.ResortScreen
import skimapper.core.SearchState

/** Keeps the resort loaded, and what is searched for and selected, when the phone is rotated. */
class ResortViewModel(private val loader: ResortLoader) : ViewModel() {
    var screen: ResortScreen by mutableStateOf(ResortScreen.Loading)
        private set

    /** Null until the user has searched since the resort was loaded. */
    var search: SearchState? by mutableStateOf(null)

    init {
        load()
    }

    fun load() {
        screen = ResortScreen.Loading
        search = null
        viewModelScope.launch { screen = loader.load() }
    }
}
