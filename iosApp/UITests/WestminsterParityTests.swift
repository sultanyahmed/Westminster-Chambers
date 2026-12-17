import CoreGraphics
import XCTest

@MainActor
final class WestminsterParityTests: XCTestCase {
    override func setUp() {
        super.setUp()
        continueAfterFailure = false
    }

    func testPublicServicesAndConsultationNavigation() {
        let app = XCUIApplication()
        app.launch()
        goHome(app)

        require("Legal advice and representation", in: app)
        tap("Legal Services", in: app)
        tap("service-family", in: app, scrolls: 4)
        require("Back", in: app)
        require("Areas of assistance", in: app)
        tap("Request Consultation", in: app, scrolls: 4)

        tap("Back to Chambers", in: app)
        require("Open consultation form", in: app)
        require("Select Family Law in the form.", in: app)
        tap("Back", in: app)
        require("Areas of assistance", in: app, scrolls: 2)
        goHome(app)
        app.terminate()
        app.launch()
        require("Legal advice and representation", in: app)
    }

    func testContactAndComplaints() {
        let app = XCUIApplication()
        app.launch()
        goHome(app)

        tap("Contact", in: app)
        require("020 7247 8458", in: app)
        require("Office hours", in: app, scrolls: 4)
        tap("Complaints handling policy", in: app, scrolls: 4)
        require("Within 7 days", in: app)
        require("Within 8 weeks", in: app)
        tap("Legal Ombudsman", in: app, scrolls: 8)
        let deadline = app.descendants(matching: .any).matching(NSPredicate(
            format: "label CONTAINS %@", "Usually, you must refer the complaint"
        )).firstMatch
        reveal(deadline, in: app, scrolls: 3)
        if !deadline.exists {
            let screenshot = XCTAttachment(screenshot: app.screenshot())
            screenshot.name = "Complaints policy"
            screenshot.lifetime = .keepAlways
            add(screenshot)
        }
        XCTAssertTrue(deadline.exists, "The expanded section should show the Ombudsman deadlines")
    }

    func testExternalContactActions() {
        let app = XCUIApplication()
        app.launch()
        goHome(app)
        tap("Contact", in: app)

        for index in 0...1 {
            tap("directions-\(index)", in: app, scrolls: 4)
            assertExternalHandoff(
                app, applications: ["com.apple.Maps", "com.apple.mobilesafari"],
                fallback: "Your device could not open directions."
            )
            app.activate()
        }

        for _ in 0..<2 { app.swipeDown() }
        tap("020 7247 8458", in: app)
        assertExternalHandoff(
            app, applications: ["com.apple.mobilephone"],
            fallback: "No phone app is available to open this number."
        )
        app.activate()

        tap("info@westminsterchambers.co.uk", in: app)
        require("Email options", in: app)
        require("Open email app", in: app)
        tap("Copy email address", in: app)
        require("Email address copied.", in: app)
        tap("Request consultation in the app", in: app)
        require("Back to Chambers", in: app)
    }

    func testDarkModePersistsAcrossLaunches() {
        let app = XCUIApplication()
        app.launch()
        goHome(app)
        tap("Settings", in: app)
        require("Dark mode", in: app)
        let initialBrightness = settingsBrightness(app)
        tapDarkModeSwitch(in: app)
        let updatedBrightness = settingsBrightness(app)
        XCTAssertGreaterThan(abs(updatedBrightness - initialBrightness), 0.35, "Settings should visibly change appearance")

        app.terminate()
        app.launch()
        goHome(app)
        tap("Settings", in: app)
        require("Dark mode", in: app)
        XCTAssertEqual(settingsBrightness(app), updatedBrightness, accuracy: 0.12, "Appearance should survive a relaunch")
        tapDarkModeSwitch(in: app)
        XCTAssertEqual(settingsBrightness(app), initialBrightness, accuracy: 0.12, "The switch should restore the original appearance")
    }

    private func tapDarkModeSwitch(in app: XCUIApplication) {
        // Compose presents the label as static text. Tap the rendered switch in the same row.
        let label = element("Dark mode", in: app)
        let rowY = (label.frame.midY - app.frame.minY) / app.frame.height
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: rowY)).tap()
    }

    private func settingsBrightness(_ app: XCUIApplication) -> Double {
        let screenshot = app.screenshot()
        guard let image = screenshot.image.cgImage,
              let context = CGContext(data: nil, width: 16, height: 16, bitsPerComponent: 8,
                                      bytesPerRow: 16, space: CGColorSpaceCreateDeviceGray(),
                                      bitmapInfo: CGImageAlphaInfo.none.rawValue),
              let data = context.data else {
            XCTFail("Could not sample the rendered Settings screen")
            return 0
        }
        context.draw(image, in: CGRect(x: 0, y: 0, width: 16, height: 16))
        let greys = UnsafeBufferPointer(start: data.assumingMemoryBound(to: UInt8.self), count: 256)
        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.name = "Settings appearance"
        attachment.lifetime = .keepAlways
        add(attachment)
        return Double(greys.reduce(0) { $0 + Int($1) }) / (256 * 255)
    }

    private func assertExternalHandoff(
        _ app: XCUIApplication,
        applications: [String],
        fallback: String? = nil
    ) {
        let candidates = applications.map { XCUIApplication(bundleIdentifier: $0) }
        let deadline = Date().addingTimeInterval(25)
        while Date() < deadline {
            if candidates.contains(where: { $0.state == .runningForeground }) { return }
            if let fallback, app.state == .runningForeground, element(fallback, in: app).exists { return }
            Thread.sleep(forTimeInterval: 0.25)
        }
        XCTFail("Expected a system app to open or the app to report an unavailable handler")
    }

    func testGuestDataControlsAreUnderPrivacy() {
        let app = XCUIApplication()
        app.launch()
        goHome(app)
        tap("Settings", in: app)
        XCTAssertFalse(element("Guest account and data", in: app).exists)
        tap("Privacy, regulation and complaints", in: app, scrolls: 5)
        require("Guest account and data", in: app, scrolls: 3)
        require("Check deletion status", in: app, scrolls: 5)
    }

    // Creates one synthetic anonymous identity on the configured development backend.
    func testGuestSessionRestoresAndSignsOut() {
        let app = XCUIApplication()
        app.launch()
        goHome(app)
        tap("Chat", in: app)

        tap("Start private chat", in: app)
        XCTAssertTrue(element("Start Enquiry", in: app).waitForExistence(timeout: 30))
        tap("Start Enquiry", in: app)
        require("Start an enquiry", in: app)
        require("Your name", in: app)
        tap("Practice area", in: app)
        tap("Other / General enquiry", in: app)
        require("Choose this if you’re unsure which service you need.", in: app)

        app.terminate()
        app.launch()
        require("Start an enquiry", in: app)
        tap("Back", in: app)
        XCTAssertTrue(element("Start Enquiry", in: app).waitForExistence(timeout: 30))
        XCTAssertFalse(element("Start private chat", in: app).exists)

        tap("Settings", in: app)
        tap("End guest session", in: app, scrolls: 5)
        tap("End session", in: app)
        tap("Back", in: app)
        XCTAssertTrue(element("Start private chat", in: app).waitForExistence(timeout: 20))
        if #available(iOS 16.4, *), let privateLink = URL(
            string: "westminster://conversation/00000000-0000-0000-0000-000000000001"
        ) {
            app.open(privateLink)
            require("Back", in: app)
            require("Start private chat", in: app)
        }
    }

    private func goHome(_ app: XCUIApplication) {
        let home = element("Home", in: app)
        let back = element("Back", in: app)
        let navigation = app.descendants(matching: .any).matching(
            NSPredicate(format: "label IN %@ OR identifier IN %@", ["Home", "Back"], ["Home", "Back"])
        ).firstMatch
        for _ in 0..<4 {
            if home.exists { break }
            guard navigation.waitForExistence(timeout: 15) else {
                return XCTFail("The app did not show navigation after launch or a back transition")
            }
            if home.exists { break }
            if back.exists { back.tap() }
        }
        tap("Home", in: app)
    }

    private func element(_ label: String, in app: XCUIApplication) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@ OR identifier == %@ OR value == %@", label, label, label)).firstMatch
    }

    private func reveal(_ element: XCUIElement, in app: XCUIApplication, scrolls: Int) {
        for _ in 0..<scrolls {
            if element.exists && element.isHittable {
                let frame = app.frame
                if element.frame.midY < frame.minY + frame.height * 0.8 { return }
            }
            let from = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.70))
            let to = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.43))
            from.press(forDuration: 0.05, thenDragTo: to, withVelocity: .slow, thenHoldForDuration: 0.2)
        }
    }

    private func tap(_ label: String, in app: XCUIApplication, scrolls: Int = 0) {
        let target = element(label, in: app)
        reveal(target, in: app, scrolls: scrolls)
        XCTAssertTrue(target.waitForExistence(timeout: 10), "Missing control: \(label)")
        target.tap()
    }

    private func require(_ label: String, in app: XCUIApplication, scrolls: Int = 0) {
        let target = element(label, in: app)
        reveal(target, in: app, scrolls: scrolls)
        XCTAssertTrue(target.waitForExistence(timeout: 10), "Missing content: \(label)")
    }
}
