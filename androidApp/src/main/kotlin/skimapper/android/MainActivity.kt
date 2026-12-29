package skimapper.android

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import skimapper.core.IncludedResort
import skimapper.core.LaunchOption
import skimapper.core.PackageFault
import skimapper.core.createResortLoader

class MainActivity : ComponentActivity() {
    private val model: ResortViewModel by viewModels {
        val fault = PackageFault.fromOption(launchOption(LaunchOption.BREAK_PACKAGE))
        val resort = IncludedResort.fromOption(launchOption(LaunchOption.RESORT))
        val loader = createResortLoader(applicationContext, resort, fault, launchOption(LaunchOption.COUNTRY))
        viewModelFactory { initializer { ResortViewModel(loader) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lightBars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(lightBars, lightBars)

        if (BuildConfig.DEBUG) {
            MapNetwork.watch(applicationContext, block = launchOption(LaunchOption.BLOCK_NETWORK) == "true")
        }
        setContent {
            // Otherwise Back closes the activity, which loses the route. Search has its own handler, which comes first.
            BackHandler { moveTaskToBack(true) }
            MaterialTheme {
                ResortScreenView(
                    model.screen,
                    model.search,
                    onSearch = model::change,
                    model.location,
                    onLocation = model::updateLocation,
                    onTryAgain = model::load,
                    model.list,
                )
            }
        }
    }

    /** Release builds ignore launch options. */
    private fun launchOption(name: String): String? = if (BuildConfig.DEBUG) intent.getStringExtra(name) else null
}
