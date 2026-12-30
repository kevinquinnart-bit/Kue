// v2026.12.30
import XCTest

/// Opens the app on a simulated iPhone, goes through the steps in steps.json and keeps a picture of each page.
final class Checks: XCTestCase {
    private struct Step: Decodable {
        var tap: String?
        var hold: String?
        /// A spot on the screen, "0.5 0.4" being half way over and a little above the middle: tapped, or held.
        var touch: String?
        var press: String?
        var type: String?
        var into: String?
        var swipe: String?
        var shot: String?
        var wait: Double?
        var see: String?
        var gone: String?
        var again: Bool?
        var back: Bool?
        var home: Bool?
        var link: String?
        var look: String?
        var maybe: Bool?
        var key: String?
        var explore: Int?
    }

    private let app = XCUIApplication()
    /// This project's folder on the Mac, which a simulated iPhone can read.
    private let home = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
        .deletingLastPathComponent()
    private let phone = XCUIApplication(bundleIdentifier: "com.apple.springboard")

    override func setUp() {
        continueAfterFailure = true
    }

    func testPages() throws {
        let file = Bundle(for: Self.self).url(forResource: "steps", withExtension: "json")!
        let steps = try JSONDecoder().decode([Step].self, from: Data(contentsOf: file))
        app.launchArguments = ["-kueChecks", "YES"]
        app.launch()
        sleep(4)
        allow()
        for (i, s) in steps.enumerated() { run(s, i) }
        XCTAssertEqual(app.state, .runningForeground, "the app stopped")
    }

    /// Says yes to anything the phone asks.
    private func allow() {
        for _ in 0..<4 {
            let words = ["Allow", "Allow While Using App", "OK", "Allow Full Access", "Allow Access to All Photos", "Continue"]
            let yes = phone.buttons.matching(NSPredicate(format: "label IN %@", words)).allElementsBoundByIndex.last
            guard let yes else { break }
            yes.tap()
            sleep(2)
        }
        if page().contains(where: { $0.label == "Turn On All" }) { health() }
    }

    /// Health asks on a page of its own over the app: everything is turned on, then allowed.
    private func health() {
        let all = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "Turn On All"))
        guard let every = all.allElementsBoundByIndex.last(where: { there($0) }) else { return }
        keep("health-asks")
        every.tap()
        sleep(2)
        // Health's page is not the app's own, so its button is pressed by where it stands.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.855)).tap()
        sleep(4)
    }

    /// Whether it can be tapped. One with no place on the page is never asked: that alone would fail the check.
    private func there(_ e: XCUIElement) -> Bool {
        let f = e.frame
        return f.width > 1 && f.height > 1 && app.frame.contains(CGPoint(x: f.midX, y: f.midY)) && e.isHittable
    }

    /// Everything on the page at one moment, topmost last. Nothing when the page is too busy to say: that is no fault yet.
    private func page() -> [XCUIElementSnapshot] {
        guard let top = try? app.snapshot() else { return [] }
        var all: [XCUIElementSnapshot] = []
        func add(_ one: XCUIElementSnapshot) {
            if one.elementType == .keyboard { return }
            all.append(one)
            one.children.forEach(add)
        }
        add(top)
        return all
    }

    private func find(_ name: String, _ wait: Double = 6) -> XCUIElement? {
        let exact = NSPredicate(format: "label == %@ OR identifier == %@ OR value == %@", name, name, name)
        let near = NSPredicate(format: "label CONTAINS %@", name)
        let end = Date().addingTimeInterval(wait)
        repeat {
            let now = page()
            let same = now.contains { $0.label == name || $0.identifier == name || $0.value as? String == name }
            if same || now.contains(where: { $0.label.contains(name) }) {
                for want in [exact, near] {
                    let all = app.descendants(matching: .any).matching(want).allElementsBoundByIndex
                    if let one = all.last(where: { there($0) }) { return one }
                }
            }
            usleep(300_000)
        } while Date() < end
        return nil
    }

    /// A picture of the page, and the words on it that VoiceOver would read.
    private func keep(_ name: String) {
        // Once the page has stopped moving: a Mac pretending to be an iPhone can take seconds over it.
        var shot = XCUIScreen.main.screenshot()
        var still = 0
        for _ in 0..<10 {
            usleep(800_000)
            let next = XCUIScreen.main.screenshot()
            still = next.pngRepresentation == shot.pngRepresentation ? still + 1 : 0
            shot = next
            if still == 2 { break }
        }
        let a = XCTAttachment(screenshot: shot)
        a.name = name
        a.lifetime = .keepAlways
        add(a)
        let words = page().filter { !$0.label.isEmpty }
            .map { ($0.elementType == .button ? "* " : "  ") + String($0.label.prefix(120)) }
        let b = XCTAttachment(string: words.joined(separator: "\n"))
        b.name = name
        b.lifetime = .keepAlways
        add(b)
    }

    /// The page's buttons, without the keyboard's own.
    private func offered() -> [String] {
        var names: [String] = []
        let screen = app.frame
        for one in page() where one.elementType == .button {
            let f = one.frame
            let seen = f.width > 1 && f.height > 1 && screen.contains(CGPoint(x: f.midX, y: f.midY))
            let known = ["", "Emoji", "Dictate", "Continue", "About this map"].contains(one.label)
            if seen && !known && !names.contains(one.label) { names.append(one.label) }
        }
        return names
    }

    /// The phone's own lesson on sliding over its keyboard, which covers it the first time.
    private func lesson() {
        let on = app.buttons["Continue"]
        if app.keyboards.count > 0 || on.exists, on.waitForExistence(timeout: 1) {
            on.tap()
            usleep(800_000)
        }
    }

    /// Opens each thing the page offers in turn, keeps a picture of it and comes back.
    private func explore(_ most: Int, _ i: Int) {
        let names = offered()
        for (n, name) in names.prefix(most).enumerated() {
            guard let e = find(name, 3) else { continue }
            e.tap()
            usleep(1_500_000)
            allow()
            let short = name.lowercased().map { $0.isLetter || $0.isNumber ? $0 : "-" }
            keep("\(i)-\(n + 1)-" + String(short.prefix(28)))
            if app.state != .runningForeground { app.activate() }
            goBack()
            if offered() != names {
                app.terminate()
                app.launch()
                sleep(3)
                allow()
            }
        }
    }

    private func spot(_ at: String) -> XCUICoordinate {
        let n = at.split(separator: " ").compactMap { Double($0) }
        return app.coordinate(withNormalizedOffset: CGVector(dx: n[0], dy: n[1]))
    }

    private func goBack() {
        let from = app.coordinate(withNormalizedOffset: CGVector(dx: 0.0, dy: 0.5))
        from.press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.8, dy: 0.5)))
        usleep(900_000)
    }

    private func run(_ s: Step, _ i: Int) {
        let maybe = s.maybe ?? false
        func missing(_ what: String) {
            if maybe { return }
            keep("missing-\(i)")
            XCTFail("step \(i): no \"\(what)\" on the page")
        }
        if let name = s.tap {
            if let e = find(name, maybe ? 2 : 6) { e.tap() } else { missing(name) }
            usleep(900_000)
        }
        if let name = s.hold {
            if let e = find(name) { e.press(forDuration: 0.9) } else { missing(name) }
            usleep(900_000)
        }
        if let at = s.touch {
            spot(at).tap()
            usleep(900_000)
        }
        if let at = s.press {
            spot(at).press(forDuration: 2.5)
            usleep(900_000)
        }
        if let text = s.type {
            if let name = s.into {
                for _ in 0..<3 {
                    if let e = find(name) { e.tap() } else { missing(name) }
                    if app.keyboards.firstMatch.waitForExistence(timeout: 12) { break }
                }
            }
            lesson()
            if app.keyboards.count == 0 {
                // A simulated iPhone sometimes keeps its keyboard away though the box is ready for it: a picture says so.
                keep("no-keyboard-\(i)")
                let ready = app.descendants(matching: .any).matching(NSPredicate(format: "hasKeyboardFocus == true"))
                if ready.count > 0 { app.typeText(text) } else { missing("a keyboard for " + text) }
            } else {
                app.typeText(text)
            }
            usleep(500_000)
        }
        if let k = s.key {
            let b = app.keyboards.buttons[k]
            if b.waitForExistence(timeout: 2) { b.tap() }
            usleep(500_000)
        }
        if let way = s.swipe {
            switch way {
            case "up": app.swipeUp()
            case "down": app.swipeDown()
            case "left": app.swipeLeft()
            default: app.swipeRight()
            }
            usleep(900_000)
        }
        if s.back == true { goBack() }
        if s.again == true {
            app.terminate()
            app.launch()
            sleep(4)
        }
        if let most = s.explore { explore(most, i) }
        if s.home == true {
            XCUIDevice.shared.press(.home)
            sleep(2)
            keep("home-\(i)")
            app.activate()
            sleep(2)
        }
        if let link = s.link {
            // One of this project's own test files is handed to the app as the Files app would.
            if #available(iOS 16.4, *), link.hasPrefix("tests/") {
                app.open(home.appendingPathComponent(link))
            } else {
                XCUIDevice.shared.system.open(URL(string: link)!)
            }
            sleep(2)
        }
        if let look = s.look {
            XCUIDevice.shared.appearance = look == "light" ? .light : .dark
            sleep(2)
        }
        if let n = s.wait { usleep(UInt32(n * 1_000_000)) }
        allow()
        if let name = s.see, find(name) == nil { missing(name) }
        if let name = s.gone, page().contains(where: { $0.label.contains(name) }) {
            keep("still-\(i)")
            XCTFail("step \(i): \"\(name)\" is still on the page")
        }
        if let name = s.shot { keep(name) }
    }
}
