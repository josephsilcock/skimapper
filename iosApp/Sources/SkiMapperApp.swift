import SkiMapperCore
import SwiftUI

@main
struct SkiMapperApp: App {
    @State private var model: ResortModel

    init() {
        #if DEBUG
        MapNetwork.shared.watch(block: launchOption(LaunchOption.shared.BLOCK_NETWORK) == "true")
        let fault = PackageFault.companion.fromOption(option: launchOption(LaunchOption.shared.BREAK_PACKAGE))
        let country = launchOption(LaunchOption.shared.COUNTRY)
        #else
        let fault: PackageFault? = nil
        let country: String? = nil
        #endif
        model = ResortModel(loader: IosResortKt.createResortLoader(fault: fault, countryOverride: country))
    }

    var body: some Scene {
        WindowGroup {
            ResortScreenView(screen: model.screen, onTryAgain: model.load)
        }
    }
}

#if DEBUG
/// iOS turns launch arguments such as `-blockNetwork true` into user defaults.
private func launchOption(_ name: String) -> String? {
    UserDefaults.standard.string(forKey: name)
}
#endif
