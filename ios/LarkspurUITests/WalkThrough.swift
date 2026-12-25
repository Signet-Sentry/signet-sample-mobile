import XCTest

/// Walks through the shop as a customer does, Signet's ID page included. Start the server with test keys first (see the README).
@MainActor
final class WalkThrough: XCTestCase {
    private let app = XCUIApplication()
    private let email = "ada-\(Int(Date().timeIntervalSince1970))@example.com"

    override func setUp() async throws {
        continueAfterFailure = false
    }

    func testACustomerSignsUpOrdersShowsAnIDAndComesBack() {
        app.launchArguments = ["-walk-through"]
        app.launch()
        if app.buttons["Sign out"].waitForExistence(timeout: 5) { app.buttons["Sign out"].tap() }
        type("First name", "Ada")
        type("Last name", "Lovelace")
        type("Email", email)
        type("Password", "climbing-42")
        enter("Create account")

        tap(app.buttons["Add Trailhead 40L pack"])
        tap(app.buttons["Place order: $129"])
        see(app.staticTexts["Thank you, Ada"])
        tap(app.buttons["Back to the shop"])

        tap(app.buttons["Add Folding camp knife"])
        tap(app.buttons["Place order: $38"])
        tap(app.buttons["Check my ID"])
        // Signet's page. With test keys it offers the ways a check can end, instead of the camera.
        tapOnPage(.button, "label BEGINSWITH 'Approved' AND label CONTAINS 'live selfie'")
        tapOnPage(.button, "label == 'Skip to the result'")
        // The page goes back to the app by itself after a moment. Its link does the same.
        if !app.staticTexts["Thank you, Ada"].waitForExistence(timeout: 10) { tapOnPage(.link, "label == 'Return to Larkspur'") }
        see(app.staticTexts["Thank you, Ada"])

        tap(app.buttons["Sign out"])
        tap(app.buttons["I have an account"])
        type("Email", email)
        type("Password", "climbing-42")
        enter("Sign in")
        see(app.staticTexts["Hello Ada. What do you need?"])
    }

    /// Creates the account or signs in. A moment later iOS offers to save the password, right over the shop. It is answered after the time a
    /// person needs to read it: answered at once, iOS 27.3 swallows the next tap.
    private func enter(_ button: String) {
        tap(app.buttons[button])
        guard app.buttons["Not Now"].waitForExistence(timeout: 10) else { return }
        Thread.sleep(forTimeInterval: 3)
        app.buttons["Not Now"].tap()
    }

    /// Taps something on Signet's page. iOS shows the page in a browser of its own, and lists what is on it under the app or under that browser.
    private func tapOnPage(_ kind: XCUIElement.ElementType, _ name: String) {
        func find(in place: XCUIApplication) -> XCUIElement { place.webViews.descendants(matching: kind).matching(NSPredicate(format: name)).firstMatch }
        let browser = XCUIApplication(bundleIdentifier: "com.apple.SafariViewService")
        for _ in 1...30 {
            if find(in: app).waitForExistence(timeout: 1) { return tap(find(in: app)) }
            if [.runningForeground, .runningBackground].contains(browser.state), find(in: browser).exists { return tap(find(in: browser)) }
        }
        XCTFail("Nothing on the page has \(name). There is:\n\(app.debugDescription)\n\(browser.debugDescription)")
    }

    private func see(_ element: XCUIElement) {
        XCTAssertTrue(element.waitForExistence(timeout: 30), "\(element) is not on the screen. There is:\n\(app.debugDescription)")
    }

    /// Taps once nothing is in front of it: a sheet of iOS's own takes a moment to close.
    private func tap(_ element: XCUIElement) {
        see(element)
        let patience = Date(timeIntervalSinceNow: 10)
        while !element.isHittable, Date() < patience { Thread.sleep(forTimeInterval: 0.2) }
        element.tap()
    }

    private func type(_ field: String, _ text: String) {
        let element = field == "Password" ? app.secureTextFields[field] : app.textFields[field]
        tap(element)
        element.typeText(text)
    }
}
