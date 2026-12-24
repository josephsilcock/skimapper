package skimapper.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import skimapper.core.ResortLoader
import skimapper.core.ResortScreen
import skimapper.core.SearchState

/** Keeps the resort loaded, and what is searched for and chosen, when the phone is rotated. */
class ResortViewModel(private val loader: ResortLoader) : ViewModel() {
    var screen: ResortScreen by mutableStateOf(ResortScreen.Loading)
        private set

    /** Null until the user has searched or chosen something since the resort was loaded. */
    var search: SearchState? by mutableStateOf(null)
        private set

    private var finding: Job? = null

    init {
        load()
    }

    fun load() {
        screen = ResortScreen.Loading
        search = null
        finding?.cancel()
        viewModelScope.launch { screen = loader.load() }
    }

    /** Also finds the route if [changed] needs a new one. */
    fun change(changed: SearchState) {
        val request = changed.route.request
        val isNew = request !== search?.route?.request
        search = changed
        if (isNew) {
            finding?.cancel()
            finding = request?.let {
                viewModelScope.launch {
                    val answer = it.find()
                    search = search?.answered(answer)
                }
            }
        }
    }
}
