import CoreLocation
import Observation
import SkiMapperCore

/// Follows the user's position while the app is on screen. It is kept only in memory, because it is private to the user.
@MainActor
@Observable
final class LocationModel: NSObject, @preconcurrency CLLocationManagerDelegate {
    private(set) var state: LocationState
    @ObservationIgnored private let manager = CLLocationManager()
    @ObservationIgnored private var checking: Task<Void, Never>?
    /// The system is asking the user, because they tapped the button.
    @ObservationIgnored private var isAsking = false

    init(state: LocationState) {
        self.state = state
        super.init()
        // Otherwise iOS can stop for good when the user stands still.
        manager.pausesLocationUpdatesAutomatically = false
        manager.delegate = self
    }

    /// The app has come on screen.
    func start() {
        guard checking == nil else { return }
        change(state.started(now: now))
        checking = Task {
            while !Task.isCancelled {
                await check()
                try? await Task.sleep(for: .seconds(1))
            }
        }
    }

    func stop() {
        checking?.cancel()
        checking = nil
        manager.stopUpdatingLocation()
    }

    /// The user has asked to see their location.
    func show() {
        Task {
            let access = await access()
            if access == .none, manager.authorizationStatus == .notDetermined {
                isAsking = true
                manager.requestWhenInUseAuthorization()
            } else {
                change(state.tapped(access: access, now: now))
                follow()
            }
        }
    }

    func mapMovedByUser() { change(state.mapMovedByUser()) }
    func searchChanged(from old: SearchState, to new: SearchState) { change(state.searchChanged(old: old, new: new)) }
    func moved() { change(state.moved()) }
    func announced() { change(state.announced()) }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        guard isAsking, manager.authorizationStatus != .notDetermined else { return }
        isAsking = false
        show()
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        // A negative accuracy means that the position isn't known.
        guard let location = locations.last, location.horizontalAccuracy >= 0 else { return }
        let position = Position(
            latitude: location.coordinate.latitude,
            longitude: location.coordinate.longitude,
            accuracyMetres: location.horizontalAccuracy,
            time: milliseconds(location.timestamp),
            isFallback: false
        )
        change(state.located(position: position, now: now))
    }

    private func check() async {
        let access = await access()
        guard !Task.isCancelled else { return }
        change(state.checked(access: access, now: now))
        follow()
    }

    private func follow() {
        if checking != nil, state.access.isAllowed {
            manager.startUpdatingLocation()
        } else {
            manager.stopUpdatingLocation()
        }
    }

    private func access() async -> LocationAccess {
        // This can take a while, so iOS warns against asking on the main thread.
        let isOn = await Task.detached { CLLocationManager.locationServicesEnabled() }.value
        guard isOn else { return .off }
        switch manager.authorizationStatus {
        case .authorizedWhenInUse, .authorizedAlways:
            return manager.accuracyAuthorization == .fullAccuracy ? .precise : .approximate
        default:
            return .none
        }
    }

    /// Leaves the screen alone if nothing on it has changed.
    private func change(_ new: LocationState) {
        if new !== state { state = new }
    }

    private var now: Int64 { milliseconds(Date()) }
    private func milliseconds(_ date: Date) -> Int64 { Int64(date.timeIntervalSince1970 * 1000) }
}
