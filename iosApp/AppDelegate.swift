import Chambers
import UIKit
import UserNotifications

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    let events = MobileEvents()

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        UNUserNotificationCenter.current().getNotificationSettings { settings in
            if settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional {
                DispatchQueue.main.async { UIApplication.shared.registerForRemoteNotifications() }
            }
        }
        return true
    }

    func requestNotifications() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .badge, .sound]) { allowed, _ in
            if allowed { DispatchQueue.main.async { UIApplication.shared.registerForRemoteNotifications() } }
        }
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        let token = deviceToken.map { String(format: "%02x", $0) }.joined()
        events.registerToken(platform: "IOS", value: token)
    }
}

final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?
    private var privacyCover: UIView?

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions) {
        guard let windowScene = scene as? UIWindowScene,
              let appDelegate = UIApplication.shared.delegate as? AppDelegate else { return }
        let host = Bundle.main.object(forInfoDictionaryKey: "WestminsterSupabaseHost") as? String ?? ""
        let key = Bundle.main.object(forInfoDictionaryKey: "WestminsterSupabaseKey") as? String ?? ""
        let privacyPolicy = Bundle.main.object(forInfoDictionaryKey: "WestminsterPrivacyPolicy") as? String ?? ""
        let versionName = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
        let controller = MainViewControllerKt.mainViewController(
            url: "https://\(host)", key: key, vault: KeychainVault(account: host),
            screenVault: KeychainVault(account: "navigation-\(host)"),
            deletionVault: KeychainVault(account: "guest-deletion-\(host)"), events: appDelegate.events,
            notifications: { [weak appDelegate] in appDelegate?.requestNotifications() },
            directions: { address in
                var components = URLComponents()
                components.scheme = "https"
                components.host = "maps.apple.com"
                if #available(iOS 18.4, *) {
                    components.path = "/directions"
                    components.queryItems = [URLQueryItem(name: "destination", value: address)]
                } else {
                    components.path = "/"
                    components.queryItems = [URLQueryItem(name: "daddr", value: address)]
                }
                return KotlinBoolean(bool: components.url.map(Self.open) ?? false)
            },
            openExternal: { value in KotlinBoolean(bool: URL(string: value).map(Self.open) ?? false) },
            copyEmailAddress: { address in UIPasteboard.general.string = address },
            privacyPolicyUrl: privacyPolicy,
            versionName: versionName
        )
        let appWindow = UIWindow(windowScene: windowScene)
        appWindow.rootViewController = controller
        appWindow.makeKeyAndVisible()
        window = appWindow
        if let url = options.urlContexts.first?.url {
            appDelegate.events.openLink(link: url.absoluteString)
        }
        if let response = options.notificationResponse {
            appDelegate.openNotification(response.notification.request.content.userInfo)
        }
    }

    func scene(_ scene: UIScene, openURLContexts URLContexts: Set<UIOpenURLContext>) {
        guard let url = URLContexts.first?.url,
              let appDelegate = UIApplication.shared.delegate as? AppDelegate else { return }
        appDelegate.events.openLink(link: url.absoluteString)
    }

    func sceneWillResignActive(_ scene: UIScene) {
        guard let window, privacyCover == nil else { return }
        let cover = UIView(frame: window.bounds)
        cover.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        cover.backgroundColor = .white
        window.addSubview(cover)
        privacyCover = cover
    }

    func sceneDidBecomeActive(_ scene: UIScene) {
        privacyCover?.removeFromSuperview()
        privacyCover = nil
    }

    private static func open(_ url: URL) -> Bool {
        guard let scheme = url.scheme, ["https", "mailto", "tel"].contains(scheme),
              UIApplication.shared.canOpenURL(url) else { return false }
        UIApplication.shared.open(url)
        return true
    }
}

extension AppDelegate: UNUserNotificationCenterDelegate {
    func userNotificationCenter(
        _ center: UNUserNotificationCenter, willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .list])
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        openNotification(response.notification.request.content.userInfo)
        completionHandler()
    }

    func openNotification(_ info: [AnyHashable: Any]) {
        if info["kind"] as? String == "APPOINTMENT" {
            events.openLink(link: "westminster://consultations")
        } else if let id = info["conversation_id"] as? String {
            events.openLink(link: "westminster://conversation/\(id)")
        }
    }
}
