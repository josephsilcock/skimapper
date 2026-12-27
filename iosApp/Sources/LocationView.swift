import SkiMapperCore
import SwiftUI

struct LocationButton: View {
    /// The side of the square that the button and its gap take up in the corner of the map.
    static let cornerSize: CGFloat = 56

    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: "location")
                .font(.system(size: 20))
                .frame(width: 44, height: 44)
                .background(Color(.systemBackground), in: .circle)
                .shadow(radius: 2, y: 1)
                .contentShape(.circle)
        }
        .accessibilityLabel(Wording.shared.SHOW_LOCATION)
        .accessibilityIdentifier(ElementId.shared.MY_LOCATION)
    }
}

/// The "Your location" section of the list.
struct LocationSection: View {
    let location: LocationState
    @Environment(\.openURL) private var openURL

    var body: some View {
        Section(Wording.shared.LOCATION_HEADING) {
            ForEach(location.rows, id: \.id) { ListRowView(row: $0) }
            // An iPhone app can only open its own settings.
            if location.settings == .app {
                Button(Wording.shared.OPEN_SETTINGS) { openURL(URL(string: UIApplication.openSettingsURLString)!) }
                    .foregroundStyle(.tint)
                    .accessibilityIdentifier(ElementId.shared.OPEN_SETTINGS)
            }
        }
    }
}
