import MapLibre
import SkiMapperCore
import SwiftUI

/// Draws the resort, `overlay` and the user's position, and moves to `focus` each time it changes. In debug builds only,
/// `onDrawn` says which of the style's layers are drawn in the current view and whether the route is behind the location
/// button, and `onCamera` says where the map is each time it stops moving.
struct ResortMap: UIViewRepresentable {
    let resort: ResortScreenReady
    let focus: MapFocus
    let overlay: MapOverlay
    let location: LocationModel
    let onState: (MapState) -> Void
    let onDrawn: (_ drawnLayers: Set<String>, _ isRouteBehindButton: Bool) -> Void
    let onCamera: (MapCamera) -> Void

    /// MapLibre crashes if it is given a style that isn't JSON, so check this before showing the map.
    static func canRead(style: String) -> Bool {
        (try? JSONSerialization.jsonObject(with: Data(style.utf8))) != nil
    }

    func makeCoordinator() -> Coordinator {
        Coordinator(self)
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
        #if DEBUG
        context.coordinator.watchDrawnLayers(of: map)
        #endif
        return FittedMapView(map: map, focus: focus)
    }

    func updateUIView(_ view: FittedMapView, context: Context) {
        let old = context.coordinator.parent
        context.coordinator.parent = self
        if old.focus !== focus { view.focus = focus }
        if old.overlay !== overlay { context.coordinator.fillOverlay(of: view.map) }
        context.coordinator.showLocation(on: view.map)
    }

    #if DEBUG
    static func dismantleUIView(_ view: FittedMapView, coordinator: Coordinator) {
        coordinator.watching?.cancel()
    }
    #endif

    @MainActor
    final class Coordinator: NSObject, @preconcurrency MLNMapViewDelegate {
        var parent: ResortMap
        private var isStyleLoaded = false
        private var locationGeoJson: String?
        private var lastMove: MapMove?
        private var isBringingCentreBack = false

        init(_ parent: ResortMap) {
            self.parent = parent
        }

        func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
            fill(MapSource.shared.RESORT, with: parent.resort.resortGeoJson, in: style)
            fillOverlay(of: mapView)
            isStyleLoaded = true
            showLocation(on: mapView)
        }

        /// Does nothing while the style is loading, because `didFinishLoading` will do it.
        func fillOverlay(of map: MLNMapView) {
            guard let style = map.style else { return }
            for (source, geoJson) in parent.overlay.geoJson { fill(source, with: geoJson, in: style) }
        }

        func mapView(_ mapView: MLNMapView, regionWillChangeWith reason: MLNCameraChangeReason, animated: Bool) {
            if !reason.isDisjoint(with: .gestures) { parent.location.mapMovedByUser() }
        }

        /// Draws the user's position if it has changed, and moves the map there if they have just asked for that.
        func showLocation(on map: MLNMapView) {
            let state = parent.location.state
            if isStyleLoaded, let style = map.style, state.geoJson != locationGeoJson {
                locationGeoJson = state.geoJson
                fill(MapSource.shared.LOCATION, with: state.geoJson, in: style)
            }
            if let move = state.move, move !== lastMove {
                lastMove = move
                map.setCenter(
                    CLLocationCoordinate2D(latitude: move.latitude, longitude: move.longitude),
                    zoomLevel: max(map.zoomLevel, move.minimumZoom?.doubleValue ?? 0),
                    animated: false
                )
                // This can run while SwiftUI is updating its views, when their state can't be changed.
                Task { parent.location.moved() }
            }
        }

        func mapViewDidFailLoadingMap(_ mapView: MLNMapView, withError error: any Error) {
            parent.onState(.failed)
        }

        func mapViewDidBecomeIdle(_ mapView: MLNMapView) {
            parent.onState(.ready)
        }

        func mapView(_ mapView: MLNMapView, regionDidChangeAnimated animated: Bool) {
            // MapLibre may still be ending the last movement, and would drop a new one started before this returns.
            if !isBringingCentreBack { Task { bringCentreBack(mapView) } }
            #if DEBUG
            let centre = mapView.centerCoordinate
            let camera = MapCamera(zoom: mapView.zoomLevel, latitude: centre.latitude, longitude: centre.longitude)
            // Moving the map can happen while SwiftUI is updating its views, when their state can't be changed.
            Task { parent.onCamera(camera) }
            #endif
        }

        /// Slides the map back if its centre has left the base map. `maximumScreenBounds` would keep the whole view
        /// inside, and so zoom in too far to show a long route on a wide, short map.
        private func bringCentreBack(_ map: MLNMapView) {
            let centre = map.centerCoordinate
            let nearest = parent.resort.baseMapArea.nearest(to: centre)
            // Ignores rounding, which would move the map for ever.
            if abs(nearest.latitude - centre.latitude) + abs(nearest.longitude - centre.longitude) > 0.00001 {
                // This ends any movement still under way, which calls `regionDidChangeAnimated` before the map is back.
                isBringingCentreBack = true
                map.setCenter(nearest, animated: true)
                isBringingCentreBack = false
            }
        }

        private func fill(_ source: String, with geoJson: String, in style: MLNStyle) {
            (style.source(withIdentifier: source) as? MLNShapeSource)?.shape =
                try? MLNShape(data: Data(geoJson.utf8), encoding: String.Encoding.utf8.rawValue)
        }

        #if DEBUG
        private(set) var watching: Task<Void, Never>?

        /// Checks all the time, because a map with a missing file may never become idle.
        func watchDrawnLayers(of map: MLNMapView) {
            watching = Task { [weak self, weak map] in
                while (try? await Task.sleep(for: .seconds(1))) != nil {
                    guard let self, let map else { return }
                    parent.onDrawn(drawnLayers(map), isRouteBehindButton(map))
                }
            }
        }

        /// Asks MapLibre what it rendered, instead of assuming that a layer in the style has been drawn.
        private func drawnLayers(_ map: MLNMapView) -> Set<String> {
            Set(MapPart.companion.allLayers.filter { layer in
                !map.visibleFeatures(in: map.bounds, styleLayerIdentifiers: [layer]).isEmpty
            })
        }

        private func isRouteBehindButton(_ map: MLNMapView) -> Bool {
            let size = LocationButton.cornerSize
            let corner = CGRect(x: map.bounds.maxX - size, y: map.bounds.maxY - size, width: size, height: size)
            let layers = Set(MapPart.companion.routeLayers)
            return !map.visibleFeatures(in: corner, styleLayerIdentifiers: layers).isEmpty
        }
        #endif
    }
}

/// Fits the map to an area when the map first has a size, and again whenever `focus` is set.
final class FittedMapView: UIView {
    let map: MLNMapView
    var focus: MapFocus {
        didSet { if isFitted { fit() } }
    }
    private var isFitted = false

    init(map: MLNMapView, focus: MapFocus) {
        self.map = map
        self.focus = focus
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
        map.minimumZoomLevel = BaseMap.shared.MIN_ZOOM
        fit()
    }

    private func fit() {
        let side = CGFloat(focus.sideMargin)
        let padding = UIEdgeInsets(top: 32, left: side, bottom: 32, right: side)
        map.setVisibleCoordinateBounds(focus.area.bounds, edgePadding: padding, animated: false, completionHandler: nil)
        if map.zoomLevel > BaseMap.shared.CLOSEST_FOCUS_ZOOM {
            map.setZoomLevel(BaseMap.shared.CLOSEST_FOCUS_ZOOM, animated: false)
        }
    }
}

private extension MLNCameraChangeReason {
    static let gestures: MLNCameraChangeReason = [
        .gesturePan, .gesturePinch, .gestureRotate, .gestureZoomIn, .gestureZoomOut, .gestureOneFingerZoom, .gestureTilt,
    ]
}

private extension MapArea {
    /// The point itself when it is inside the area.
    func nearest(to point: CLLocationCoordinate2D) -> CLLocationCoordinate2D {
        CLLocationCoordinate2D(
            latitude: min(max(point.latitude, south), north), longitude: min(max(point.longitude, west), east)
        )
    }

    var bounds: MLNCoordinateBounds {
        MLNCoordinateBounds(
            sw: CLLocationCoordinate2D(latitude: south, longitude: west),
            ne: CLLocationCoordinate2D(latitude: north, longitude: east)
        )
    }
}
