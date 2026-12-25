// v2026.12.25
import XCTest

/// Opens the app on a simulated iPhone, goes through the steps in steps.json and keeps a picture of each page.
final class Checks: XCTestCase {
    private struct Step: Decodable {
        var tap: String?
        var hold: String?
        var type: String?
        var into: String?
        var swipe: String?
        var shot: String?
        var wait: Double?
        var see: String?
        var back: Bool?
        var home: Bool?
        var link: String?
        var maybe: Bool?
        var key: String?
        var explore: Int?
    }

    private let app = XCUIApplication()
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
        health()
    }

    /// Health asks on a page of its own over the app: everything is turned on, then allowed.
    private func health() {
        let all = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "Turn On All"))
        guard let every = all.allElementsBoundByIndex.last(where: { there($0) }) else { return }
        keep("health-asks")
        every.tap()
        sleep(1)
        let yes = app.navigationBars.buttons["Allow"]
        if yes.exists { yes.tap() } else { app.buttons.matching(identifier: "Allow").allElementsBoundByIndex.last?.tap() }
        sleep(3)
    }

    /// Whether it can be tapped. One with no place on the page is never asked: that alone would fail the check.
    private func there(_ e: XCUIElement) -> Bool {
        let f = e.frame
        return f.width > 1 && f.height > 1 && app.frame.contains(CGPoint(x: f.midX, y: f.midY)) && e.isHittable
    }

    private func find(_ name: String, _ wait: Double = 6) -> XCUIElement? {
        let exact = NSPredicate(format: "label == %@ OR identifier == %@ OR value == %@", name, name, name)
        let near = NSPredicate(format: "label CONTAINS %@", name)
        let end = Date().addingTimeInterval(wait)
        repeat {
            for want in [exact, near] {
                let all = app.descendants(matching: .any).matching(want).allElementsBoundByIndex
                if let one = all.last(where: { there($0) }) { return one }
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
        let words = app.debugDescription.components(separatedBy: "\n").compactMap { line -> String? in
            guard let at = line.range(of: "label: '") else { return nil }
            return (line.contains("Button") ? "* " : "  ") + line[at.upperBound...].prefix(120)
        }
        let b = XCTAttachment(string: words.joined(separator: "\n"))
        b.name = name
        b.lifetime = .keepAlways
        add(b)
    }

    /// The page's buttons, without the keyboard's own.
    private func offered() -> [String] {
        let known = app.keyboards.buttons.allElementsBoundByIndex.map { $0.label }
        let keys = Set(known + ["Emoji", "Dictate", "Continue", "About this map"])
        var names: [String] = []
        for b in app.buttons.allElementsBoundByIndex {
            let name = b.label
            if name.isEmpty || names.contains(name) || keys.contains(name) || !there(b) { continue }
            names.append(name)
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
        if let text = s.type {
            if let name = s.into {
                if let e = find(name) { e.tap() } else { missing(name) }
                usleep(700_000)
            }
            lesson()
            app.typeText(text)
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
        if let most = s.explore { explore(most, i) }
        if s.home == true {
            XCUIDevice.shared.press(.home)
            sleep(2)
            keep("home-\(i)")
            app.activate()
            sleep(2)
        }
        if let link = s.link {
            XCUIDevice.shared.system.open(URL(string: link)!)
            sleep(2)
        }
        if let n = s.wait { usleep(UInt32(n * 1_000_000)) }
        allow()
        if let name = s.see, find(name) == nil { missing(name) }
        if let name = s.shot { keep(name) }
    }
}
