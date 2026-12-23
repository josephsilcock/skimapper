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

    init(resort: ResortScreenReady) {
        self.resort = resort
        mapState = ResortMap.canRead(style: resort.mapStyle) ? .loading : .failed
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
                list
            }
        }
    }

    @ViewBuilder private var map: some View {
        if mapState == .failed {
            CentredMessage(text: Wording.shared.MAP_FAILED, id: ElementId.shared.MAP_FAILED) {}
        } else {
            ResortMap(resort: resort, onState: { mapState = $0 }, onDrawn: { drawn = $0 }, onCamera: { camera = $0 })
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Wording.shared.mapLabel(resortName: resort.resortName))
            .accessibilityIdentifier(ElementId.shared.MAP)
        }
    }

    private var list: some View {
        List {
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
        ForEach(rows, id: \.id) { row in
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
}
