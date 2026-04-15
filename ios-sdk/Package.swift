// swift-tools-version: 5.9
// NeuroNotify iOS SDK — Swift Package

import PackageDescription

let package = Package(
    name: "NeuroNotifySDK",
    platforms: [
        .iOS(.v14),
        .macOS(.v12),
        .watchOS(.v7)
    ],
    products: [
        .library(
            name: "NeuroNotifySDK",
            targets: ["NeuroNotifySDK"]
        )
    ],
    targets: [
        .target(
            name: "NeuroNotifySDK",
            path: "Sources/NeuroNotifySDK"
        ),
        .testTarget(
            name: "NeuroNotifySDKTests",
            dependencies: ["NeuroNotifySDK"],
            path: "Tests/NeuroNotifySDKTests"
        )
    ]
)
