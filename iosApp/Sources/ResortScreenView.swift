import SkiMapperCore
import SwiftUI

struct ResortScreenView: View {
    let screen: ResortScreen
    let onTryAgain: () -> Void

    var body: some View {
        switch screen {
        case let message as ResortScreenMessage:
            CentredMessage(text: message.text, id: ElementId.shared.MESSAGE) {
                if message.canRetry {
                    Button(Wording.shared.TRY_AGAIN, action: onTryAgain)
                        .buttonStyle(.borderedProminent)
                        .accessibilityIdentifier(ElementId.shared.TRY_AGAIN)
                }
            }
        case let resort as ResortScreenReady:
            ResortView(resort: resort)
        default:
            CentredMessage(text: Wording.shared.LOADING, id: ElementId.shared.LOADING) {}
        }
    }
}

private struct CentredMessage<Action: View>: View {
    let text: String
    let id: String
    @ViewBuilder let action: Action

    var body: some View {
        ViewThatFits(in: .vertical) {
            content
            ScrollView { content }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var content: some View {
        VStack(spacing: 16) {
            Text(text)
                .multilineTextAlignment(.center)
                .accessibilityIdentifier(id)
            action
        }
        .padding(24)
    }
}

private struct ResortView: View {
    let resort: ResortScreenReady
    @State private var mapState: MapState
    @State private var drawn: Set<String> = []
    @State private var isRouteBehindButton = false
    @State private var camera: MapCamera?
    @State private var search: SearchState
    @State private var location: LocationModel
    /// How many times the user has asked for their location.
    @State private var taps = 0
    @Environment(\.scenePhase) private var scenePhase
    /// The identifier of the element that VoiceOver is on, if it is one that the app moves it to.
    @AccessibilityFocusState private var focused: String?
    @State private var startRow = RowPosition()
    /// Tells VoiceOver what was cleared.
    @State private var tellingCleared: Task<Void, Never>?
    /// Whether to say the route's result even though VoiceOver isn't on it. It stays on the button after a new limit or
    /// an update, and may have moved on if finding the user's location took a while.
    @State private var isResultAwaited = false
    /// Moves VoiceOver to what was chosen.
    @State private var movingToChoice: Task<Void, Never>?

    init(resort: ResortScreenReady) {
        self.resort = resort
        mapState = ResortMap.canRead(style: resort.mapStyle) ? .loading : .failed
        search = resort.search
        location = LocationModel(state: resort.location)
    }

    /// Search covers the map and list instead of replacing them, so that they are as they were when it closes.
    var body: some View {
        ZStack {
            mapAndList
                .ignoresSafeArea(.keyboard) // Otherwise the map gets shorter while search is open.
                .accessibilityHidden(search.isOpen)
            if search.isOpen {
                SearchView(search: $search, location: location.state)
            }
        }
        .task(id: search.route.request.map { ObjectIdentifier($0) }) {
            // The core ignores the answer if an end or the limit has changed meanwhile. Finding a route never fails.
            guard let request = search.route.request, let answer = try? await request.find() else { return }
            search = search.answered(answer: answer)
        }
        .onChange(of: search) { old, new in
            location.searchChanged(from: old, to: new)
            if let choice = new.choice, choice !== old.choice, choice.isMyLocation { location.show() }
        }
        .onChange(of: location.state) { _, state in search = search.locationChanged(location: state) }
    }

    private var mapAndList: some View {
        GeometryReader { screen in
            VStack(spacing: 0) {
                searchButton
                map.frame(height: screen.size.height * 0.35)
                Text(resort.credit)
                    .font(.caption2)
                    // It has to be visible in full, so it can't grow until it fills the screen.
                    .dynamicTypeSize(...DynamicTypeSize.accessibility1)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 4)
                    .accessibilityIdentifier(ElementId.shared.CREDIT)
                Divider()
                list
            }
        }
        .onChange(of: scenePhase, initial: true) {
            switch scenePhase {
            case .active: location.start()
            case .background: location.stop()
            default: break // Something such as a system prompt is on top.
            }
        }
        .onChange(of: location.state.announcement) { _, announcement in
            guard let announcement else { return }
            location.announced()
            Task {
                var announcement = AttributedString(announcement)
                if let movingToChoice {
                    // Moving VoiceOver to a new start would cut this short, so wait until it is reading that.
                    await movingToChoice.value
                    try? await Task.sleep(for: .milliseconds(500))
                    announcement.accessibilitySpeechAnnouncementPriority = .low // Waits until it has read it.
                }
                AccessibilityNotification.Announcement(announcement).post()
            }
        }
    }

    private var searchButton: some View {
        Button { search = search.opened() } label: {
            Text(Wording.shared.SEARCH)
                // It is always on the screen, so it can't grow until it fills it.
                .dynamicTypeSize(...DynamicTypeSize.accessibility1)
                .searchBox()
        }
        .buttonStyle(.plain)
        .padding(.horizontal, 16)
        .padding(.vertical, 4)
        .accessibilityIdentifier(ElementId.shared.SEARCH)
        .accessibilityFocused($focused, equals: ElementId.shared.SEARCH)
    }

    @ViewBuilder private var map: some View {
        if mapState == .failed {
            CentredMessage(text: Wording.shared.MAP_FAILED, id: ElementId.shared.MAP_FAILED) {}
        } else {
            ResortMap(
                resort: resort,
                focus: search.focus,
                overlay: search.overlay,
                location: location,
                onState: { mapState = $0 },
                onDrawn: { layers, isBehind in
                    drawn = layers
                    isRouteBehindButton = isBehind
                },
                onCamera: { camera = $0 }
            )
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Wording.shared.mapLabel(resortName: resort.resortName))
            .accessibilityIdentifier(ElementId.shared.MAP)
            .overlay(alignment: .bottomTrailing) {
                LocationButton {
                    taps += 1
                    location.show()
                }
                .padding(12)
            }
        }
    }

    private var list: some View {
        ScrollViewReader { reader in
            rows
                // A new list starts at the top, where the choice or the user's location is shown.
                .id(ListStart(choice: search.choice.map { ObjectIdentifier($0) }, taps: taps))
                .onChange(of: search.choice) { _, choice in
                    isResultAwaited = false
                    movingToChoice = Task {
                        // VoiceOver chooses an item of its own when search closes, so wait until it has.
                        try? await Task.sleep(for: .milliseconds(500))
                        // What was chosen can be off a small screen, and VoiceOver can only be moved to something on it.
                        if let choice, choice.elementId != ElementId.shared.SELECTED {
                            reader.scrollTo(choice.elementId)
                            try? await Task.sleep(for: .milliseconds(100))
                        }
                        focused = choice?.elementId
                        isResultAwaited = search.route.isWaitingForLocation
                        movingToChoice = nil
                    }
                }
                .onChange(of: search.clearing) { _, clearing in
                    tellingCleared?.cancel()
                    guard let clearing else { return }
                    let isRoute = clearing.elementId == ElementId.shared.ROUTE_START
                    if isRoute { reader.scrollTo(clearing.elementId) }
                    tellingCleared = Task {
                        try? await Task.sleep(for: .milliseconds(100)) // Until the list has scrolled.
                        guard !Task.isCancelled else { return }
                        if isRoute { startRow.show() }
                        // VoiceOver chooses an item of its own when the button goes, so wait until it has.
                        try? await Task.sleep(for: .milliseconds(400))
                        guard !Task.isCancelled else { return }
                        var announcement = AttributedString(clearing.announcement)
                        announcement.accessibilitySpeechAnnouncementPriority = .high
                        AccessibilityNotification.Announcement(announcement).post()
                        focused = clearing.elementId
                    }
                }
                .onChange(of: search.route.status) { _, status in
                    if isResultAwaited {
                        announceResult()
                        return
                    }
                    // Until VoiceOver is on the status it will read the new words when it gets there.
                    guard let status, focused == ElementId.shared.ROUTE_STATUS else { return }
                    AccessibilityNotification.Announcement(status).post()
                }
        }
    }

    /// Says what came of a new limit or an update, but not that the route is being found.
    private func announceResult() {
        let route = search.route
        guard let status = route.status, route.request == nil else { return }
        isResultAwaited = route.isWaitingForLocation
        Task {
            // VoiceOver reads the limit's button when the menu closes, which would cut this short.
            try? await Task.sleep(for: .milliseconds(500))
            guard search.route === route else { return }
            var announcement = AttributedString(status)
            announcement.accessibilitySpeechAnnouncementPriority = .high
            AccessibilityNotification.Announcement(announcement).post()
        }
    }

    private var rows: some View {
        List {
            if let selected = search.selected {
                Section(Wording.shared.SELECTED_HEADING) {
                    ListRowView(row: selected).accessibilityFocused($focused, equals: selected.id)
                    Button(Wording.shared.CLEAR) { search = search.cleared() }
                        .foregroundStyle(.tint)
                        .accessibilityIdentifier(ElementId.shared.CLEAR)
                }
            }
            if !location.state.rows.isEmpty { LocationSection(location: location.state) }
            Section(Wording.shared.ROUTE_HEADING) {
                routeChoices
                rows(search.route.steps)
            }
            Section(Wording.shared.KEY_HEADING) { Key(entries: search.key) }
            Section(Wording.shared.LIFTS_HEADING) { rows(resort.lifts) }
            Section(Wording.shared.RUNS_HEADING) { rows(resort.runs) }
            #if DEBUG
            Section(Wording.shared.DIAGNOSTICS_HEADING) {
                rows(MapDiagnosticsKt.diagnosticRows(
                    loadedFrom: resort.loadedFrom,
                    state: mapState,
                    drawnLayers: drawn,
                    isRouteBehindButton: isRouteBehindButton,
                    camera: camera,
                    networkRequests: Int32(MapNetwork.shared.requests)
                ))
            }
            #endif
        }
        .listStyle(.plain)
        .accessibilityIdentifier(ElementId.shared.LIST)
    }

    /// A row for each, because the list can only scroll to a whole row.
    private var routeChoices: some View {
        Group {
            routeButton(search.route.startButton) { search = search.openedForStart() }
                .background(RowMarker(position: startRow))
            routeButton(search.route.endButton) { search = search.openedForEnd() }
            limitMenu
            if let status = search.route.status {
                Text(status)
                    .fixedSize(horizontal: false, vertical: true) // Otherwise the largest text can be cut off.
                    .accessibilityIdentifier(ElementId.shared.ROUTE_STATUS)
                    .accessibilityFocused($focused, equals: ElementId.shared.ROUTE_STATUS)
                    .id(ElementId.shared.ROUTE_STATUS)
            }
            ForEach(search.route.notes, id: \.id) {
                ListRowView(row: $0).fixedSize(horizontal: false, vertical: true)
            }
            if search.route.canUpdate {
                Button {
                    let old = search.route.status
                    search = search.routeUpdated(location: location.state)
                    isResultAwaited = true
                    // The same words are still the answer to the tap.
                    if search.route.status == old { announceResult() }
                } label: {
                    Text(Wording.shared.UPDATE_ROUTE).frame(minHeight: 44).contentShape(.rect)
                }
                .foregroundStyle(.tint)
                .accessibilityIdentifier(ElementId.shared.UPDATE_ROUTE)
            }
            if search.route.canClear {
                Button(Wording.shared.CLEAR_ROUTE) { search = search.routeCleared() }
                    .foregroundStyle(.tint)
                    .accessibilityIdentifier(ElementId.shared.CLEAR_ROUTE)
            }
        }
        .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
        .listRowSeparator(.hidden, edges: .top)
    }

    private var limitMenu: some View {
        let choices = search.route.limitChoices
        let current = Binding {
            choices.first { $0.isCurrent }?.id
        } set: { id in
            guard let choice = choices.first(where: { $0.id == id }), !choice.isCurrent else { return }
            let old = search.route.status
            search = search.limited(choice: choice, location: location.state)
            isResultAwaited = search.route.request != nil || search.route.isWaitingForLocation
                || search.route.status != old
        }
        return Menu {
            Picker(search.route.limitButton.heading, selection: current) {
                ForEach(choices, id: \.id) { choice in
                    Text(choice.words)
                        .accessibilityIdentifier(choice.id)
                        .tag(Optional(choice.id))
                }
            }
        } label: {
            routeButtonLabel(search.route.limitButton)
        }
        .menuOrder(.fixed) // Otherwise the choices are upside down when the menu opens upwards.
        .menuStyle(.button)
        .buttonStyle(.plain)
        .accessibilityLabel(search.route.limitButton.label)
        .accessibilityIdentifier(search.route.limitButton.id)
    }

    private func routeButtonLabel(_ button: RouteButton) -> some View {
        VStack(alignment: .leading) {
            Text(button.heading).font(.footnote)
            Text(button.title)
            if let detail = button.detail {
                Text(detail).font(.footnote)
            }
        }
        .padding(.vertical, 8)
        .searchBox()
    }

    private func routeButton(_ button: RouteButton, action: @escaping () -> Void) -> some View {
        Button(action: action) { routeButtonLabel(button) }
            .buttonStyle(.plain)
            .accessibilityLabel(button.label)
            .accessibilityIdentifier(button.id)
            .accessibilityFocused($focused, equals: button.id)
            .id(button.id)
    }

    private func rows(_ rows: [ListRow]) -> some View {
        ForEach(rows, id: \.id) { ListRowView(row: $0) }
    }
}

/// A list with a new one of these starts at its top.
private struct ListStart: Hashable {
    let choice: ObjectIdentifier?
    let taps: Int
}

/// Finds a row of the list. SwiftUI can scroll to a row, but leaves it under the pinned heading of its section.
@MainActor
private final class RowPosition {
    fileprivate weak var marker: UIView?

    /// Scrolls until the whole row is in view, or its top if there is no room for it all.
    func show() {
        guard let cell: UICollectionViewCell = marker?.container(), let list: UICollectionView = cell.container(),
              let path = list.indexPath(for: cell) else { return }
        let heading = list.layoutAttributesForSupplementaryElement(
            ofKind: UICollectionView.elementKindSectionHeader,
            at: IndexPath(item: 0, section: path.section)
        )?.frame.height ?? 0
        let top = cell.frame.minY - heading
        if top < list.bounds.minY || cell.frame.maxY > list.bounds.maxY - list.adjustedContentInset.bottom {
            list.contentOffset.y = top
        }
    }
}

private struct RowMarker: UIViewRepresentable {
    let position: RowPosition

    func makeUIView(context: Context) -> UIView {
        let marker = UIView()
        position.marker = marker
        return marker
    }

    func updateUIView(_ marker: UIView, context: Context) {}
}

private extension UIView {
    func container<Container: UIView>() -> Container? {
        sequence(first: self, next: \.superview).lazy.compactMap { $0 as? Container }.first
    }
}

struct ListRowView: View {
    let row: ListRow

    var body: some View {
        VStack(alignment: .leading) {
            Text(row.title)
            if let detail = row.detail {
                Text(detail).font(.footnote)
            }
        }
        // One label, so that VoiceOver reads the name, kind and difficulty together.
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(row.label)
        .accessibilityIdentifier(row.id)
    }
}

private struct Key: View {
    let entries: [KeyEntry]
    /// Wide enough for most entries on one line. Longer ones wrap.
    @ScaledMetric(relativeTo: .footnote) private var columnWidth = 150

    var body: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: columnWidth), spacing: 16)], alignment: .leading, spacing: 8) {
            ForEach(entries, id: \.id) { entry in
                HStack(spacing: 8) {
                    Sample(line: entry.line)
                    Text(entry.words)
                        .font(.footnote)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(entry.words)
                .accessibilityIdentifier(entry.id)
            }
        }
    }
}

private struct Sample: View {
    let line: KeyLine

    var body: some View {
        Canvas { context, size in
            var path = Path()
            path.move(to: CGPoint(x: 0, y: size.height / 2))
            path.addLine(to: CGPoint(x: size.width, y: size.height / 2))
            let style = StrokeStyle(lineWidth: line.width, dash: line.dashes.map { CGFloat($0.doubleValue) })
            context.stroke(path, with: .color(Color(rgb: line.colour)), style: style)
        }
        .frame(width: 32, height: 16)
        .background(Color(rgb: KeyLine.companion.BACKGROUND))
    }
}

private extension Color {
    init(rgb: Int32) {
        self.init(
            red: Double(rgb >> 16 & 0xff) / 255,
            green: Double(rgb >> 8 & 0xff) / 255,
            blue: Double(rgb & 0xff) / 255
        )
    }
}
