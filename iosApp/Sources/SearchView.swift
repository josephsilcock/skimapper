import SkiMapperCore
import SwiftUI

struct SearchView: View {
    @Binding var search: SearchState
    let location: LocationState
    @FocusState private var isTyping: Bool
    @State private var announced: String?

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 16) {
                TextField(search.prompt, text: Binding { search.text } set: { search = search.typed(text: $0) })
                    .focused($isTyping)
                    .submitLabel(.search)
                    .autocorrectionDisabled() // Names of runs aren't in dictionaries.
                    .accessibilityIdentifier(ElementId.shared.SEARCH_TEXT)
                    .searchBox()
                    // The text field is only as tall as its text, so the rest of the box has to pass taps on to it.
                    .contentShape([.interaction, .accessibility], .rect)
                    .onTapGesture { isTyping = true }
                Button { search = search.cancelled() } label: {
                    Text(Wording.shared.CANCEL).frame(minHeight: 44).contentShape(.rect)
                }
                .accessibilityIdentifier(ElementId.shared.SEARCH_CANCEL)
            }
            // They are always on the screen, so they can't grow until they fill it.
            .dynamicTypeSize(...DynamicTypeSize.accessibility1)
            .padding(.horizontal, 16)
            .padding(.vertical, 4)
            Divider()
            results
        }
        // Behind the keyboard too, which lets some of what it covers show through.
        .background { Color(.systemBackground).ignoresSafeArea() }
        .onAppear {
            isTyping = true
            announced = search.status
        }
        .task(id: search.text) {
            // Each letter typed cuts off what VoiceOver is saying, so wait for a pause.
            try? await Task.sleep(for: .milliseconds(500))
            guard !Task.isCancelled, search.status != announced else { return }
            announced = search.status
            var announcement = AttributedString(search.status)
            announcement.accessibilitySpeechAnnouncementPriority = .low // Waits until VoiceOver has read the letter typed.
            AccessibilityNotification.Announcement(announcement).post()
        }
    }

    private var results: some View {
        ScrollViewReader { reader in
            List {
                // It scrolls with the results, because large text and a keyboard leave little room for them.
                Text(search.status)
                    .id(ElementId.shared.SEARCH_STATUS)
                    .accessibilityIdentifier(ElementId.shared.SEARCH_STATUS)
                ForEach(search.results, id: \.row.id) { result in
                    Button { search = search.chosen(result: result, location: location) } label: { ListRowView(row: result.row) }
                        .foregroundStyle(.primary)
                }
            }
            .listStyle(.plain)
            .onChange(of: search.text) { reader.scrollTo(ElementId.shared.SEARCH_STATUS, anchor: .top) }
        }
    }
}

extension View {
    /// The look of a place to type a search.
    func searchBox() -> some View {
        frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            .padding(.horizontal, 12)
            .background(Color(.secondarySystemBackground), in: .rect(cornerRadius: 10))
    }
}
