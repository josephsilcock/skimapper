package skimapper.android

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import skimapper.core.LocationState
import skimapper.core.ResortLoader
import skimapper.core.ResortScreen
import skimapper.core.SearchState

/** Keeps the resort, what is searched for and chosen, and the user's position, when Android restarts the screen. */
class ResortViewModel(private val loader: ResortLoader) : ViewModel() {
    var screen: ResortScreen by mutableStateOf(ResortScreen.Loading)
        private set

    /** Null until the user has searched or chosen something since the resort was loaded. */
    var search: SearchState? by mutableStateOf(null)
        private set

    /**
     * The place in the list. Here so that it lasts exactly as long as the route. Android would bring back a remembered one
     * after it had closed the app, without the route.
     */
    val list = LazyListState()

    private var finding: Job? = null

    /** Null until the resort has loaded. Kept only in memory, because it is private to the user. */
    var location: LocationState? by mutableStateOf(null)
        private set

    init {
        load()
    }

    fun load() {
        screen = ResortScreen.Loading
        search = null
        location = null
        finding?.cancel()
        viewModelScope.launch {
            val loaded = loader.load()
            location = (loaded as? ResortScreen.Ready)?.location
            screen = loaded
        }
    }

    /** Also finds the route if [changed] needs a new one. */
    fun change(changed: SearchState) {
        val shown = search ?: (screen as? ResortScreen.Ready)?.search
        val request = changed.route.request
        val isNew = request !== search?.route?.request
        search = changed
        if (isNew) {
            finding?.cancel()
            finding = request?.let {
                viewModelScope.launch {
                    val answer = it.find()
                    search?.let { change(it.answered(answer)) }
                }
            }
        }
        if (shown != null) updateLocation { it.searchChanged(shown, changed) }
    }

    /** Also changes the route if it starts from the user's location. */
    fun updateLocation(change: (LocationState) -> LocationState) {
        val changed = location?.let(change) ?: return
        location = changed
        search?.let {
            val located = it.locationChanged(changed)
            if (located !== it) change(located)
        }
    }
}
