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
    @State private var camera: MapCamera?
    @State private var location: LocationModel
    /// How many times the user has asked for their location.
    @State private var taps = 0
    @Environment(\.scenePhase) private var scenePhase

    init(resort: ResortScreenReady) {
        self.resort = resort
        mapState = ResortMap.canRead(style: resort.mapStyle) ? .loading : .failed
        location = LocationModel(state: resort.location)
    }

    var body: some View {
        GeometryReader { screen in
            VStack(spacing: 0) {
                map.frame(height: screen.size.height * 0.4)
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
                list.id(taps) // A new list starts at the top, where "Your location" is.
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
            AccessibilityNotification.Announcement(announcement).post()
        }
    }

    @ViewBuilder private var map: some View {
        if mapState == .failed {
            CentredMessage(text: Wording.shared.MAP_FAILED, id: ElementId.shared.MAP_FAILED) {}
        } else {
            ResortMap(
                resort: resort,
                location: location,
                onState: { mapState = $0 },
                onDrawn: { drawn = $0 },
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
        List {
            if !location.state.rows.isEmpty { LocationSection(location: location.state) }
            Section(Wording.shared.KEY_HEADING) { Key(entries: resort.key) }
            Section(Wording.shared.ROUTE_HEADING) {
                if resort.steps.isEmpty {
                    Text(Wording.shared.NO_ROUTE).accessibilityIdentifier(ElementId.shared.NO_ROUTE)
                }
                rows(resort.steps)
            }
            Section(Wording.shared.LIFTS_HEADING) { rows(resort.lifts) }
            Section(Wording.shared.RUNS_HEADING) { rows(resort.runs) }
            #if DEBUG
            Section(Wording.shared.DIAGNOSTICS_HEADING) {
                rows(MapDiagnosticsKt.diagnosticRows(
                    loadedFrom: resort.loadedFrom,
                    state: mapState,
                    drawnLayers: drawn,
                    camera: camera,
                    networkRequests: Int32(MapNetwork.shared.requests)
                ))
            }
            #endif
        }
        .listStyle(.plain)
        .accessibilityIdentifier(ElementId.shared.LIST)
    }

    private func rows(_ rows: [ListRow]) -> some View {
        ForEach(rows, id: \.id) { ListRowView(row: $0) }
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
