import Observation
import SkiMapperCore

@MainActor
@Observable
final class ResortModel {
    private(set) var screen: ResortScreen = ResortScreenLoading.shared
    @ObservationIgnored private let loader: ResortLoader

    init(loader: ResortLoader) {
        self.loader = loader
        load()
    }

    func load() {
        screen = ResortScreenLoading.shared
        Task {
            // The core turns every problem into a message to show, so this only throws if it is cancelled.
            guard let loaded = try? await loader.load() else { return }
            screen = loaded
        }
    }
}
