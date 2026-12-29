package skimapper.android

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.layout.onSizeChanged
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
import skimapper.core.ListRow
import skimapper.core.SearchResult
import skimapper.core.SearchState
import skimapper.core.Wording

@Composable
fun SearchView(search: SearchState, credit: String, onSearch: (SearchState) -> Unit, onChoose: (SearchResult) -> Unit) {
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

    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(list) {
        // The keyboard covers half of the list.
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start) keyboard?.hide() }
    }
    var creditHeight by remember { mutableStateOf(0) }

    BackHandler { onSearch(search.cancelled()) }
    Surface(Modifier.fillMaxSize()) {
        // The keyboard covers the credit. Above it they would both take room from the list.
        val covered = WindowInsets.ime.union(WindowInsets(bottom = creditHeight))
        Column(
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .windowInsetsPadding(covered),
        ) {
            if (!isShort) searchBar()
            LazyColumn(Modifier.fillMaxSize(), list) {
                if (isShort) item { searchBar() }
                item {
                    Text(
                        search.status,
                        Modifier
                            .testTag(ElementId.SEARCH_STATUS)
                            // Only at the top, where each change of the text puts it. TalkBack takes a scroll for a change,
                            // and reads this in place of the row that it went to.
                            .semantics { if (!list.canScrollBackward) liveRegion = LiveRegionMode.Polite }
                            .padding(16.dp, 8.dp),
                    )
                }
                for (section in search.everything) {
                    item(section.heading) { Heading(section.heading) }
                    items(section.items, key = { it.row.id }) { ItemButton(it.row) { onChoose(it.result) } }
                }
                items(search.results, key = { it.row.id }) { ItemButton(it.row) { onChoose(it) } }
            }
        }
        val system = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        Box(contentAlignment = Alignment.BottomStart) {
            Column(Modifier.fillMaxWidth().onSizeChanged { creditHeight = it.height }.readInOrder(ReadingOrder.CREDIT)) {
                HorizontalDivider()
                MapText {
                    Credit(
                        credit,
                        Modifier
                            .windowInsetsPadding(system.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                            .testTag(ElementId.SEARCH_CREDIT),
                    )
                }
            }
        }
    }
}

@Composable
private fun ItemButton(row: ListRow, onClick: () -> Unit) {
    ListRowView(row, Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick))
}

@Composable
private fun SearchBar(text: String, prompt: String, onType: (String) -> Unit, onCancel: () -> Unit) {
    // Starts with the cursor at the end, because the text is already there after the phone is rotated.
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
