import SkiMapperCore
import SwiftUI

/// The sheet, and what stands on it: the location button and the credit. In landscape the sheet is a panel down the left
/// side, with the search control at its top. It is one view for both, so that the list stays where it is when the phone is
/// turned. It keeps the drag to itself, so that nothing else has to be worked out again as the sheet follows the finger.
struct SheetView<Search: View, Above: View, Low: View, Rows: View>: View {
    let sheet: Sheet
    let layout: ScreenLayout
    @AccessibilityFocusState.Binding var focused: String?
    let onHeight: (SheetHeight) -> Void
    /// Says how high the sheet has to be to show all of `low`.
    let onLowContent: (Double) -> Void
    @ViewBuilder let search: Search
    @ViewBuilder let above: Above
    /// What to show below the heading at the low height.
    @ViewBuilder let low: Low
    /// What to show there at the other heights.
    @ViewBuilder let rows: Rows

    /// How far the heading has been dragged down.
    @GestureState private var drag: CGFloat?
    @State private var headingHeight = 0.0
    @State private var lowHeight = 0.0
    @Environment(\.accessibilityReduceMotion) private var reducesMotion

    private var hasPanel: Bool { layout.shape.size.hasPanel }
    private var system: Edges { layout.shape.system }

    private var height: Double {
        let settled = layout.sheetHeight(height: sheet.height)
        guard let drag else { return settled }
        return layout.dragged(height: settled - drag, sheet: sheet)
    }

    /// While it is dragged, it already shows what it would settle at.
    private var isLow: Bool {
        !hasPanel && (drag == nil ? sheet.height : layout.nearest(height: height, sheet: sheet)) == .low
    }

    private var animation: Animation? { drag == nil && !reducesMotion ? .snappy(duration: 0.25) : nil }

    var body: some View {
        let height = height
        ZStack(alignment: .bottomTrailing) {
            above
                .padding(.leading, hasPanel ? layout.shape.size.panelWidth : 0)
                .animation(animation) { $0.padding(.bottom, hasPanel ? 0 : height) }
            content
                .frame(width: hasPanel ? layout.shape.size.panelWidth : nil)
                .animation(animation) { $0.frame(height: height, alignment: .top) }
                .background {
                    UnevenRoundedRectangle(topLeadingRadius: hasPanel ? 0 : 16, topTrailingRadius: hasPanel ? 0 : 16)
                        .fill(Color(.systemBackground))
                        .shadow(color: .black.opacity(0.2), radius: 6)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
        .onChange(of: headingHeight + lowHeight + system.bottom, initial: true) { _, height in onLowContent(height) }
    }

    private var content: some View {
        VStack(spacing: 0) {
            if hasPanel {
                search
                panelHeading
            } else {
                heading.onGeometryChange(for: Double.self, of: { Double($0.size.height) }) { headingHeight = $0 }
            }
            Divider()
            ZStack(alignment: .top) {
                // Always there, because the height of the low sheet depends on it.
                ScrollView {
                    low.onGeometryChange(for: Double.self, of: { Double($0.size.height) }) { if !hasPanel { lowHeight = $0 } }
                }
                .opacity(isLow ? 1 : 0)
                .accessibilityHidden(!isLow)
                .allowsHitTesting(isLow)
                rows
                    .opacity(isLow ? 0 : 1)
                    .accessibilityHidden(isLow)
                    .allowsHitTesting(!isLow)
            }
            .accessibilityElement(children: .contain)
            .accessibilitySortPriority(ReadingOrder.list)
        }
        .padding(.leading, hasPanel ? system.left : 0)
        .padding(.top, hasPanel ? system.top : 0)
        .clipped()
    }

    private var panelHeading: some View {
        Text(sheet.heading)
            .font(.title3.bold())
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .accessibilityAddTraits(.isHeader)
            .accessibilityIdentifier(ElementId.shared.SHEET_HEADING)
            .accessibilityFocused($focused, equals: ElementId.shared.SHEET_HEADING)
            .accessibilitySortPriority(ReadingOrder.heading)
    }

    private var heading: some View {
        Button { change(to: sheet.next) } label: {
            VStack(spacing: 4) {
                Capsule().fill(Color(.systemGray2)).frame(width: 36, height: 5)
                Text(sheet.heading).font(.title3.bold()).frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .highPriorityGesture(
            DragGesture(minimumDistance: 5, coordinateSpace: .global)
                .updating($drag) { value, drag, _ in drag = value.translation.height }
                .onEnded { value in
                    let end = layout.sheetHeight(height: sheet.height) - value.translation.height
                    onHeight(layout.nearest(height: layout.dragged(height: end, sheet: sheet), sheet: sheet))
                }
        )
        .accessibilityLabel(sheet.label)
        .accessibilityActions {
            if let taller = sheet.taller { Button(Wording.shared.MAKE_TALLER) { change(to: taller) } }
            if let shorter = sheet.shorter { Button(Wording.shared.MAKE_SHORTER) { change(to: shorter) } }
        }
        .accessibilityIdentifier(ElementId.shared.SHEET_HEADING)
        .accessibilityFocused($focused, equals: ElementId.shared.SHEET_HEADING)
        .accessibilitySortPriority(ReadingOrder.heading)
    }

    private func change(to height: SheetHeight) {
        onHeight(height)
        AccessibilityNotification.Announcement(height.words).post()
    }
}

/// The order in which VoiceOver goes through the screen, highest first.
enum ReadingOrder {
    static let search = 6.0
    static let map = 5.0
    static let locationButton = 4.0
    static let credit = 3.0
    static let heading = 2.0
    static let list = 1.0
}
