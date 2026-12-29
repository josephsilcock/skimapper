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
    @State private var isRouteCovered = false
    @State private var camera: MapCamera?
    @State private var screenMiddle: ScreenMiddle?
    @State private var search: SearchState
    @State private var location: LocationModel
    /// Nil until they have been measured.
    @State private var searchHeight: Double?
    @State private var creditHeight: Double?
    @State private var lowContent = 0.0
    @State private var keyHeading: Double?
    @State private var keyEntries: Double?
    /// How many times the list has gone back to its top.
    @State private var listStarts = 0
    @Environment(\.dynamicTypeSize) private var textSize
    @Environment(\.scenePhase) private var scenePhase
    /// The identifier of the element that VoiceOver is on, if it is one that the app moves it to.
    @AccessibilityFocusState private var focused: String?
    @State private var startRow = RowPosition()
    /// The first row after **Clear route**.
    @State private var resultRow = RowPosition()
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
                SearchView(search: $search, location: location.state, credit: resort.credit)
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
            let system = screen.safeAreaInsets
            let size = ScreenSize(
                width: screen.size.width + system.leading + system.trailing,
                height: screen.size.height + system.top + system.bottom
            )
            let edges = Edges(left: system.leading, top: system.top, right: system.trailing, bottom: system.bottom)
            let shape = ScreenShape(size: size, system: edges, search: searchHeight ?? 0, credit: creditHeight ?? 0)
            let layout = ScreenLayout(shape: shape, lowContent: lowContent)
            let covered = layout.covered(height: search.sheet.height)
            let keyContent = keyHeading.flatMap { heading in keyEntries.map { heading + $0 + system.bottom } }
            ZStack(alignment: .topLeading) {
                map(layout, keyContent: keyContent)
                #if DEBUG
                diagnosticsForTests.padding(.leading, covered.left).padding(.top, covered.top)
                #endif
                // Lets the status bar be read over the map.
                Color(.systemBackground).opacity(0.7).frame(height: system.top).accessibilityHidden(true)
                if !size.hasPanel { searchButton.padding(.top, system.top) }
                SheetView(
                    sheet: search.sheet,
                    layout: layout,
                    focused: $focused,
                    onHeight: { search = search.withSheet(height: $0) },
                    onLowContent: { lowContent = $0 },
                    keyContent: keyContent,
                    onKeyHeading: { keyHeading = $0 },
                    onCloseKey: { search = search.keyClosed() }
                ) {
                    searchButton
                } above: {
                    VStack(alignment: .trailing, spacing: 0) {
                        if mapState != .failed && layout.hasLocationButton(sheet: search.sheet) {
                            LocationButton {
                                search = search.locationShown()
                                listStarts += 1
                                location.show()
                            }
                            .accessibilitySortPriority(ReadingOrder.locationButton)
                            .padding(12)
                            .padding(.trailing, system.trailing)
                        }
                        creditBar(system: system, hasPanel: size.hasPanel)
                    }
                } low: {
                    lowRows
                } rows: {
                    list.contentMargins(.bottom, system.bottom, for: .scrollContent)
                } key: {
                    key.contentMargins(.bottom, system.bottom, for: .scrollContent)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .ignoresSafeArea()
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
                .dynamicTypeSize(...largestMapText)
                .searchBox()
                .shadow(color: .black.opacity(0.2), radius: 2, y: 1)
        }
        .buttonStyle(.plain)
        .padding(.horizontal, 16)
        .padding(.vertical, 4)
        .accessibilityIdentifier(ElementId.shared.SEARCH)
        .accessibilityFocused($focused, equals: ElementId.shared.SEARCH)
        .accessibilitySortPriority(ReadingOrder.search)
        .onGeometryChange(for: Double.self, of: { Double($0.size.height) }) { searchHeight = $0 }
    }

    /// The credit, and the button for the map's key.
    private func creditBar(system: EdgeInsets, hasPanel: Bool) -> some View {
        HStack(spacing: 0) {
            Credit(text: resort.credit, id: ElementId.shared.CREDIT)
                .accessibilitySortPriority(ReadingOrder.credit)
            Button { search = search.keyTapped() } label: {
                Text(Wording.shared.KEY)
                    .font(.footnote.weight(.semibold))
                    .dynamicTypeSize(...largestMapText)
                    .padding(.horizontal, 12)
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(.rect)
            }
            .accessibilityLabel(search.keyButtonLabel)
            .accessibilityIdentifier(ElementId.shared.KEY_BUTTON)
            .accessibilityFocused($focused, equals: ElementId.shared.KEY_BUTTON)
            .accessibilitySortPriority(ReadingOrder.keyButton)
        }
        .padding(.trailing, system.trailing)
        .padding(.leading, hasPanel ? 0 : system.leading)
        .padding(.bottom, hasPanel ? system.bottom : 0)
        .background(Color(.systemBackground).opacity(0.93))
        .onGeometryChange(for: Double.self, of: { Double($0.size.height) }) { creditHeight = $0 }
    }

    #if DEBUG
    private var diagnostics: [ListRow] {
        MapDiagnosticsKt.diagnosticRows(
            loadedFrom: resort.loadedFrom,
            state: mapState,
            drawnLayers: drawn,
            isRouteCovered: isRouteCovered,
            camera: camera,
            screenMiddle: screenMiddle,
            networkRequests: Int32(MapNetwork.shared.requests)
        )
    }

    /// Has what the tests read, so that they don't have to open the key. It can't be seen or touched.
    private var diagnosticsForTests: some View {
        VStack(spacing: 0) {
            ForEach(diagnostics, id: \.id) { row in
                Color.clear
                    .frame(width: 3, height: 3)
                    .accessibilityElement()
                    .accessibilityLabel(row.label)
                    .accessibilityIdentifier(row.id)
            }
        }
        .allowsHitTesting(false)
    }
    #endif

    @ViewBuilder private func map(_ layout: ScreenLayout, keyContent: Double?) -> some View {
        let keyContent = search.sheet.isKeyOpen ? keyContent : nil
        if mapState == .failed {
            let covered = keyContent.map(layout.coveredWithKey) ?? layout.covered(height: search.sheet.height)
            CentredMessage(text: Wording.shared.MAP_FAILED, id: ElementId.shared.MAP_FAILED) {}
                .padding(covered.insets)
                .accessibilitySortPriority(ReadingOrder.map)
        } else if searchHeight != nil, creditHeight != nil {
            // The map aims at what the rest of the screen leaves uncovered, so that had to be measured first.
            ResortMap(
                resort: resort,
                focus: search.focus,
                overlay: search.overlay,
                location: location,
                layout: layout,
                sheet: search.sheet.height,
                onState: { mapState = $0 },
                onDrawn: { layers, isCovered, middle in
                    drawn = layers
                    isRouteCovered = isCovered
                    screenMiddle = middle
                },
                onCamera: { camera = $0 }
            )
            .accessibilityElement(children: .ignore)
            // Otherwise touching the sheet with VoiceOver on selects the map behind it.
            .contentShape(
                .accessibility,
                Path((keyContent.map(layout.areaAboveKey) ?? layout.areaInView(height: search.sheet.height)).rect)
            )
            .accessibilityLabel(Wording.shared.mapLabel(resortName: resort.resortName))
            .accessibilityIdentifier(ElementId.shared.MAP)
            .accessibilitySortPriority(ReadingOrder.map)
        }
    }

    private var list: some View {
        ScrollViewReader { reader in
            rows
                // A new list starts at the top, where the choice or the user's location is shown.
                .id(listStarts)
                .onChange(of: search.choice) { _, choice in
                    isResultAwaited = false
                    // While a route is being found, the list waits for the answer.
                    if choice?.elementId != ElementId.shared.SHEET_HEADING { listStarts += 1 }
                    movingToChoice = Task {
                        // VoiceOver chooses an item of its own when search closes, so wait until it has.
                        try? await Task.sleep(for: .milliseconds(500))
                        // What was chosen can be off a small screen, and VoiceOver can only be moved to something on it.
                        let destination = search.destination
                        if let destination, ![ElementId.shared.SELECTED, ElementId.shared.SHEET_HEADING].contains(destination) {
                            reader.scrollTo(destination)
                            try? await Task.sleep(for: .milliseconds(100))
                        }
                        focused = destination
                        movingToChoice = nil
                        if destination == ElementId.shared.SHEET_HEADING {
                            isResultAwaited = true
                            // VoiceOver is reading the heading, which may not say all of the result.
                            if search.route.announcement != search.sheet.heading { announceResult(priority: .low) }
                        } else {
                            isResultAwaited = search.route.isWaitingForLocation
                        }
                    }
                }
                .onChange(of: search.listMove) { _, move in
                    guard let move else { return }
                    let isRoute = move.target == .route
                    let first = search.route.aboveSteps.first ?? search.route.steps.first
                    if let first { reader.scrollTo(first.id, anchor: isRoute ? .top : nil) }
                    Task {
                        // Until the list has scrolled, and the sheet has grown if it was low.
                        try? await Task.sleep(for: .milliseconds(isRoute ? 50 : 300))
                        resultRow.show(atTop: isRoute)
                        if move.movesScreenReader, movingToChoice == nil { focused = search.destination }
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
                .onChange(of: search.keyMove) { _, move in
                    guard let move else { return }
                    Task {
                        // VoiceOver chooses an item of its own when what it was on goes, so wait until it has.
                        try? await Task.sleep(for: .milliseconds(search.sheet.isKeyOpen ? 100 : 400))
                        if search.keyMove === move { focused = move.elementId }
                    }
                }
                .onChange(of: search.route.announcement) { _, result in
                    if isResultAwaited {
                        announceResult()
                        return
                    }
                    // Until VoiceOver is on the message it will read the new words when it gets there.
                    guard let result, focused == ElementId.shared.ROUTE_STATUS else { return }
                    AccessibilityNotification.Announcement(result).post()
                }
        }
    }

    /// Says what came of a new end or limit or an update, but not that the route is being found.
    private func announceResult(priority: AttributeScopes.AccessibilityAttributes.AnnouncementPriorityAttribute.Value = .high) {
        let route = search.route
        guard let result = route.announcement, route.request == nil else { return }
        isResultAwaited = route.isWaitingForLocation
        Task {
            // VoiceOver reads the limit's button when the menu closes, which would cut this short.
            try? await Task.sleep(for: .milliseconds(500))
            guard search.route === route else { return }
            var announcement = AttributedString(result)
            announcement.accessibilitySpeechAnnouncementPriority = priority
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
                routeRows(search.route.aboveSteps)
                rows(search.route.steps)
                routeRows(search.route.belowSteps)
            }
        }
        .listStyle(.plain)
        .accessibilityIdentifier(ElementId.shared.LIST)
    }

    /// The map's key. Only its entries count towards the sheet's height, not the diagnostics.
    private var key: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Key(entries: search.key)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                    .onGeometryChange(for: Double.self, of: { Double($0.size.height) }) { keyEntries = $0 }
                #if DEBUG
                Text(Wording.shared.DIAGNOSTICS_HEADING).font(.headline).padding(16).accessibilityAddTraits(.isHeader)
                ForEach(MapDiagnosticsKt.diagnosticRowsForList(rows: diagnostics), id: \.id) { row in
                    ListRowView(row: row).padding(.horizontal, 16).padding(.vertical, 8)
                }
                #endif
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    /// A row for each, because the list can only scroll to a whole row.
    private var routeChoices: some View {
        Group {
            routeButton(search.route.startButton) { search = search.openedForStart() }
                .background(RowMarker(position: startRow))
            routeButton(search.route.endButton) { search = search.openedForEnd() }
            limitMenu
            if search.route.canClear {
                Button(Wording.shared.CLEAR_ROUTE) { search = search.routeCleared() }
                    .foregroundStyle(.tint)
                    .accessibilityIdentifier(ElementId.shared.CLEAR_ROUTE)
            }
        }
        .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
        .listRowSeparator(.hidden, edges: .top)
    }

    private func routeRows(_ rows: [ListRow]) -> some View {
        ForEach(rows, id: \.id) { routeRow($0).background(marker(for: $0)) }
            .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
            .listRowSeparator(.hidden, edges: .top)
    }

    /// A row about the route, which can be the button that updates it.
    @ViewBuilder private func routeRow(_ row: ListRow) -> some View {
        switch row.id {
        case ElementId.shared.UPDATE_ROUTE:
            Button(action: updateRoute) {
                Text(row.title).frame(minHeight: 44).contentShape(.rect)
            }
            .foregroundStyle(.tint)
            .accessibilityIdentifier(row.id)
        case ElementId.shared.ROUTE_STATUS:
            Text(row.title)
                .fixedSize(horizontal: false, vertical: true) // Otherwise the largest text can be cut off.
                .accessibilityIdentifier(row.id)
                .accessibilityFocused($focused, equals: row.id)
        default:
            ListRowView(row: row).fixedSize(horizontal: false, vertical: true)
        }
    }

    /// Below the heading of the low sheet.
    private var lowRows: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(search.route.atLow(hasLargeText: textSize > largestMapText), id: \.id) {
                routeRow($0).padding(.horizontal, 16).padding(.vertical, 4)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func updateRoute() {
        let old = search.route.announcement
        search = search.routeUpdated(location: location.state)
        isResultAwaited = true
        // The same words are still the answer to the tap.
        if search.route.announcement == old { announceResult() }
    }

    /// Finds the first row after **Clear route**.
    @ViewBuilder private func marker(for row: ListRow) -> some View {
        if row.id == (search.route.aboveSteps.first ?? search.route.steps.first)?.id { RowMarker(position: resultRow) }
    }

    private var limitMenu: some View {
        let choices = search.route.limitChoices
        let current = Binding {
            choices.first { $0.isCurrent }?.id
        } set: { id in
            guard let choice = choices.first(where: { $0.id == id }), !choice.isCurrent else { return }
            let old = search.route.announcement
            search = search.limited(choice: choice, location: location.state)
            isResultAwaited = search.route.request != nil || search.route.isWaitingForLocation
                || search.route.announcement != old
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
        ForEach(rows, id: \.id) { ListRowView(row: $0).background(marker(for: $0)) }
    }
}

/// Text over the map stops growing here, at 1.3 times the normal size. It would otherwise leave no room for the map.
private let largestMapText = DynamicTypeSize.xxLarge

struct Credit: View {
    let text: String
    let id: String

    var body: some View {
        Text(text)
            .font(.caption2)
            .dynamicTypeSize(...largestMapText)
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityIdentifier(id)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16)
            .padding(.vertical, 4)
    }
}

extension Edges {
    var insets: EdgeInsets { EdgeInsets(top: top, leading: left, bottom: bottom, trailing: right) }
}

/// Finds a row of the list. SwiftUI can scroll to a row, but leaves it under the pinned heading of its section.
@MainActor
private final class RowPosition {
    fileprivate weak var marker: UIView?

    /// Scrolls until the whole row is in view, or its top if there is no room for it all. With `atTop`, always puts it
    /// at the top, or as near it as the list can scroll.
    func show(atTop: Bool = false) {
        guard let cell: UICollectionViewCell = marker?.container(), let list: UICollectionView = cell.container(),
              let path = list.indexPath(for: cell) else { return }
        let heading = list.layoutAttributesForSupplementaryElement(
            ofKind: UICollectionView.elementKindSectionHeader,
            at: IndexPath(item: 0, section: path.section)
        )?.frame.height ?? 0
        let top = cell.frame.minY - heading
        if atTop || top < list.bounds.minY || cell.frame.maxY > list.bounds.maxY - list.adjustedContentInset.bottom {
            let end = list.contentSize.height + list.adjustedContentInset.bottom - list.bounds.height
            list.contentOffset.y = max(min(top, end), -list.adjustedContentInset.top)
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
