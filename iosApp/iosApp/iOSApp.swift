import SwiftUI
import FirebaseCore
import GoogleMobileAds
import StoreKit
import ComposeApp

@main
struct iOSApp: App {

    init() {
        // Initialize Firebase (Crashlytics). GoogleService-Info.plist is gitignored and not in
        // the repo (DUE-31); FirebaseApp.configure() raises if it is missing, so skip it then.
        if Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil,
           FirebaseApp.app() == nil {
            FirebaseApp.configure()
        }

        // Initialize Google Mobile Ads
        MobileAds.shared.start(completionHandler: nil)

        // Set up the AdMob factory for Kotlin interop
        AdMobManager_iosKt.adMobViewControllerFactory = { adUnitId in
            return AdMobViewController(adUnitId: adUnitId)
        }

        // Initialize StoreKit manager for in-app purchases
        StoreKitManager.shared.initialize()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
