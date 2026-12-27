package skimapper.android

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import skimapper.core.ElementId
import skimapper.core.SearchResult
import skimapper.core.SearchState
import skimapper.core.Wording

@Composable
fun SearchView(search: SearchState, onSearch: (SearchState) -> Unit, onChoose: (SearchResult) -> Unit) {
    val list = rememberLazyListState()
    // On a phone on its side, a keyboard and large text can leave less room than one result needs, so everything
    // scrolls. The status scrolls either way.
    val isShort = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val searchBar = @Composable {
        SearchBar(
            search.text,
            search.prompt,
            onType = {
                onSearch(search.typed(it))
                list.requestScrollToItem(0)
            },
            onCancel = { onSearch(search.cancelled()) },
        )
    }

    BackHandler { onSearch(search.cancelled()) }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            if (!isShort) searchBar()
            LazyColumn(Modifier.fillMaxSize(), list) {
                if (isShort) item { searchBar() }
                item {
                    Text(
                        search.status,
                        Modifier
                            .testTag(ElementId.SEARCH_STATUS)
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .padding(16.dp, 8.dp),
                    )
                }
                items(search.results, key = { it.row.id }) { result ->
                    ListRowView(
                        result.row,
                        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { onChoose(result) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchBar(text: String, prompt: String, onType: (String) -> Unit, onCancel: () -> Unit) {
    // Starts with the cursor at the end, because the text is already there if Android restarts the screen.
    var value by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    val textField = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { textField.requestFocus() }

    Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        TextField(
            value,
            onValueChange = {
                val isTyped = it.text != value.text
                value = it
                if (isTyped) onType(it.text)
            },
            Modifier
                .weight(1f)
                .focusRequester(textField)
                .testTag(ElementId.SEARCH_TEXT),
            placeholder = { Text(prompt) },
            singleLine = true,
            // Names of runs aren't in dictionaries.
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        )
        TextButton(onCancel, Modifier.testTag(ElementId.SEARCH_CANCEL)) { Text(Wording.CANCEL) }
    }
    HorizontalDivider()
}
