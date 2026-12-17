import Chambers
import UIKit
import UserNotifications
import WebKit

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
    private static let darkModeKey = "westminster.darkMode"

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions) {
        guard let windowScene = scene as? UIWindowScene,
              let appDelegate = UIApplication.shared.delegate as? AppDelegate else { return }
        let host = Bundle.main.object(forInfoDictionaryKey: "WestminsterSupabaseHost") as? String ?? ""
        let key = Bundle.main.object(forInfoDictionaryKey: "WestminsterSupabaseKey") as? String ?? ""
        let privacyPolicy = Bundle.main.object(forInfoDictionaryKey: "WestminsterPrivacyPolicy") as? String ?? ""
        let versionName = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
        let darkMode = UserDefaults.standard.bool(forKey: Self.darkModeKey)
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
            openConsultationForm: { [weak self] value, script in
                KotlinBoolean(bool: self?.openConsultationForm(value, script: script) ?? false)
            },
            privacyPolicyUrl: privacyPolicy,
            versionName: versionName,
            initialDarkMode: darkMode,
            saveDarkMode: { [weak self] enabled in
                let darkMode = enabled.boolValue
                UserDefaults.standard.set(darkMode, forKey: SceneDelegate.darkModeKey)
                self?.window?.overrideUserInterfaceStyle = darkMode ? .dark : .light
            }
        )
        let appWindow = UIWindow(windowScene: windowScene)
        appWindow.overrideUserInterfaceStyle = darkMode ? .dark : .light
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
        cover.backgroundColor = .systemBackground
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

    private func openConsultationForm(_ value: String, script: String) -> Bool {
        guard let url = URL(string: value), ConsultationFormController.isChambersURL(url),
              let root = window?.rootViewController, root.presentedViewController == nil else { return false }
        let form = ConsultationFormController(url: url, requiredFieldsScript: script)
        root.present(UINavigationController(rootViewController: form), animated: true)
        return true
    }
}

private final class ConsultationFormController: UIViewController, WKNavigationDelegate {
    private let url: URL
    private let configuration = WKWebViewConfiguration()

    static func isChambersURL(_ url: URL) -> Bool {
        url.scheme == "https" && url.host == "westminsterchambers.com"
    }

    init(url: URL, requiredFieldsScript: String) {
        self.url = url
        configuration.websiteDataStore = .nonPersistent()
        configuration.userContentController.addUserScript(
            WKUserScript(source: requiredFieldsScript, injectionTime: .atDocumentEnd, forMainFrameOnly: true)
        )
        super.init(nibName: nil, bundle: nil)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("Use init(url:requiredFieldsScript:)") }

    override func loadView() {
        let browser = WKWebView(frame: .zero, configuration: configuration)
        browser.navigationDelegate = self
        view = browser
        navigationItem.title = "Request a consultation"
        navigationItem.leftBarButtonItem = UIBarButtonItem(
            title: "Back to Chambers", style: .plain, target: self, action: #selector(closeForm)
        )
        browser.load(URLRequest(url: url))
    }

    @objc private func closeForm() { dismiss(animated: true) }

    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        if action.targetFrame?.isMainFrame == false {
            decisionHandler(.allow)
            return
        }
        decisionHandler(action.request.url.map(Self.isChambersURL) == true ? .allow : .cancel)
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        if (error as NSError).code == NSURLErrorCancelled { return }
        let alert = UIAlertController(title: "The Chambers form could not be loaded",
                                      message: "Check your connection and try again.", preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "Try again", style: .default) { _ in
            webView.load(URLRequest(url: self.url))
        })
        alert.addAction(UIAlertAction(title: "Back to Chambers", style: .cancel) { _ in self.closeForm() })
        present(alert, animated: true)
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
