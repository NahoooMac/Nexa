// swift-tools-version:5.9
import PackageDescription

// The iPhone app's money logic: reading bank SMS, balances, de-duplication and savings tips.
// A port of the Android app's tested rules; both are checked against fixtures/sms-cases.json.
let package = Package(
    name: "NexaCore",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [.library(name: "NexaCore", targets: ["NexaCore"])],
    targets: [
        .target(name: "NexaCore"),
        .testTarget(name: "NexaCoreTests", dependencies: ["NexaCore"]),
    ]
)
