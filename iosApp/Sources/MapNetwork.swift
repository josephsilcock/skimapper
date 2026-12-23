#if DEBUG
import Foundation
import MapLibre
import Observation

/// Counts the network requests that the map tries to make, and can make them all fail.
@Observable
final class MapNetwork: NSObject, MLNNetworkConfigurationDelegate, @unchecked Sendable {
    static let shared = MapNetwork()

    /// Only used on the main thread.
    private(set) var requests = 0

    func watch(block: Bool) {
        let network = MLNNetworkConfiguration.sharedManager
        network.delegate = self
        if block {
            let session = URLSessionConfiguration.ephemeral
            session.protocolClasses = [BlockedNetwork.self]
            network.sessionConfiguration = session
        }
    }

    func willSend(_ request: NSMutableURLRequest) -> NSMutableURLRequest {
        DispatchQueue.main.async { self.requests += 1 }
        return request
    }
}

/// Fails every request that a session makes.
private final class BlockedNetwork: URLProtocol {
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func startLoading() {
        client?.urlProtocol(self, didFailWithError: URLError(.notConnectedToInternet))
    }
    override func stopLoading() {}
}
#endif
