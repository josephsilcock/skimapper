import MapLibre
import SkiMapperCore
import SwiftUI

/// Draws the resort. `onChange` gives the map's state and, in debug builds, which parts it has drawn.
struct ResortMap: UIViewRepresentable {
    let resort: ResortScreenReady
    let onChange: (MapState, Set<MapPart>) -> Void

    /// MapLibre crashes if it is given a style that isn't JSON, so check this before showing the map.
    static func canRead(style: String) -> Bool {
        (try? JSONSerialization.jsonObject(with: Data(style.utf8))) != nil
    }

    func makeCoordinator() -> Coordinator {
        Coordinator(resort: resort, onChange: onChange)
    }

    func makeUIView(context: Context) -> FittedMapView {
        // The map loads its first style before it can have a delegate, so start with an empty one. Without any style
        // it would try to download a default.
        let map = MLNMapView(frame: .zero, styleJSON: #"{"version": 8, "sources": {}, "layers": []}"#)
        map.delegate = context.coordinator
        map.styleJSON = resort.mapStyle
        // The credit is always on the screen, so the map doesn't need its own.
        map.attributionButton.isHidden = true
        map.logoView.isHidden = true
        // VoiceOver reads the map as one item, and the list says what is on it.
        map.accessibilityElementsHidden = true
        return FittedMapView(map: map, area: resort.mapArea)
    }

    func updateUIView(_ view: FittedMapView, context: Context) {
        context.coordinator.onChange = onChange
    }

    @MainActor
    final class Coordinator: NSObject, @preconcurrency MLNMapViewDelegate {
        private let resort: ResortScreenReady
        var onChange: (MapState, Set<MapPart>) -> Void

        init(resort: ResortScreenReady, onChange: @escaping (MapState, Set<MapPart>) -> Void) {
            self.resort = resort
            self.onChange = onChange
        }

        func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
            fill(MapSource.shared.RESORT, with: resort.resortGeoJson, in: style)
            fill(MapSource.shared.ROUTE, with: resort.routeGeoJson, in: style)
        }

        func mapViewDidFailLoadingMap(_ mapView: MLNMapView, withError error: any Error) {
            onChange(.failed, [])
        }

        func mapViewDidBecomeIdle(_ mapView: MLNMapView) {
            onChange(.ready, drawnParts(mapView))
        }

        private func fill(_ source: String, with geoJson: String, in style: MLNStyle) {
            (style.source(withIdentifier: source) as? MLNShapeSource)?.shape =
                try? MLNShape(data: Data(geoJson.utf8), encoding: String.Encoding.utf8.rawValue)
        }

        /// Asks MapLibre what it rendered, instead of assuming that a layer in the style has been drawn.
        private func drawnParts(_ map: MLNMapView) -> Set<MapPart> {
            #if DEBUG
            Set(MapPart.entries.filter { part in
                !map.visibleFeatures(in: map.bounds, styleLayerIdentifiers: Set(part.layers)).isEmpty
            })
            #else
            []
            #endif
        }
    }
}

/// Fits the map to an area once, when the map first has a size.
final class FittedMapView: UIView {
    private let map: MLNMapView
    private let area: MapArea
    private var isFitted = false

    init(map: MLNMapView, area: MapArea) {
        self.map = map
        self.area = area
        super.init(frame: .zero)
        addSubview(map)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("Not used") }

    override func layoutSubviews() {
        super.layoutSubviews()
        map.frame = bounds
        guard !isFitted, !bounds.isEmpty else { return }
        isFitted = true
        map.layoutIfNeeded() // Otherwise the map still works from its old size.
        let bounds = MLNCoordinateBounds(
            sw: CLLocationCoordinate2D(latitude: area.south, longitude: area.west),
            ne: CLLocationCoordinate2D(latitude: area.north, longitude: area.east)
        )
        let padding = UIEdgeInsets(top: 32, left: 32, bottom: 32, right: 32)
        map.setVisibleCoordinateBounds(bounds, edgePadding: padding, animated: false, completionHandler: nil)
    }
}
