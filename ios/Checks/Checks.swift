// v2027.01.01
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
        /// Words to wait for, four minutes at most: a Mac pretending to be an iPhone can be slow to have them.
        var until: String?
        var see: String?
        var gone: String?
        var again: Bool?
        var back: Bool?
        var home: Bool?
        var link: String?
        /// Words of a notice to wait for with the app closed: it is tapped, and opens the app again.
        var notice: String?
        /// "KueDiary|Add a task": with the app closed its icon is held, and that is picked from what it offers.
        var icon: String?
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

    /// What the phone's questions are answered with.
    private static let yes = ["Allow", "Allow While Using App", "OK", "Allow Full Access", "Allow Access to All Photos", "Continue"]

    override func setUp() {
        continueAfterFailure = true
        // A question that comes up late, as something under it is tapped: left to itself the check says no to it.
        addUIInterruptionMonitor(withDescription: "a question") { asked in
            for word in Checks.yes where asked.buttons[word].exists {
                asked.buttons[word].tap()
                return true
            }
            return false
        }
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
            let yes = phone.buttons.matching(NSPredicate(format: "label IN %@", Checks.yes)).allElementsBoundByIndex.last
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

    /// Whether it is in sight, though a page under it answers for its place: one drawn over another can be so.
    private func seen(_ e: XCUIElement) -> Bool {
        let f = e.frame
        guard f.width > 1 && f.height > 1 && app.frame.contains(CGPoint(x: f.midX, y: f.midY)) else { return false }
        let keys = app.keyboards.firstMatch
        return !keys.exists || f.midY < keys.frame.minY
    }

    /// A tap, on the spot where it stands when it can't be tapped as itself.
    private func press(_ e: XCUIElement) {
        if e.isHittable { e.tap() } else { e.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap() }
    }

    /// What has this name on the page. With [sure] it is one that has to be there.
    private func find(_ name: String, _ wait: Double = 6, sure: Bool = false) -> XCUIElement? {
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
        if sure {
            for want in [exact, near] {
                let all = app.descendants(matching: .any).matching(want).allElementsBoundByIndex
                if let one = all.last(where: { seen($0) }) { return one }
            }
        }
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

    /// "{+3}" in what is typed is the time three minutes from now.
    private func timed(_ text: String) -> String {
        guard let at = text.range(of: #"\{\+\d+\}"#, options: .regularExpression) else { return text }
        let minutes = Double(text[at].dropFirst(2).dropLast()) ?? 3
        let said = DateFormatter()
        said.locale = Locale(identifier: "en_US_POSIX")
        said.dateFormat = "h:mm a"
        return text.replacingCharacters(in: at, with: said.string(from: Date().addingTimeInterval(minutes * 60)).lowercased())
    }

    /// The app's icon held on the home screen, and one of the things it offers picked.
    private func offered(_ name: String, _ wanted: String, _ i: Int) -> Bool {
        app.terminate()
        XCUIDevice.shared.press(.home)
        sleep(2)
        let icon = phone.icons[name]
        for _ in 0..<4 {
            if icon.exists && icon.isHittable { break }
            phone.swipeLeft()
            sleep(1)
        }
        guard icon.exists && icon.isHittable else { return false }
        icon.press(forDuration: 1.8)
        let one = phone.buttons.matching(NSPredicate(format: "label CONTAINS %@", wanted)).firstMatch
        guard one.waitForExistence(timeout: 6) else { return false }
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = "icon-\(i)"
        a.lifetime = .keepAlways
        add(a)
        one.tap()
        _ = app.wait(for: .runningForeground, timeout: 30)
        sleep(5)
        return true
    }

    /// With the app closed only the phone can tell: its notice is waited for, kept as a picture and tapped.
    private func told(_ words: String, _ i: Int) -> Bool {
        app.terminate()
        let banner = phone.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", words)).firstMatch
        let end = Date().addingTimeInterval(270)
        while !banner.exists {
            if Date() > end { return false }
            usleep(400_000)
        }
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = "notice-\(i)"
        a.lifetime = .keepAlways
        add(a)
        banner.tap()
        _ = app.wait(for: .runningForeground, timeout: 30)
        sleep(5)
        return true
    }

    private func spot(_ at: String) -> XCUICoordinate {
        let n = at.split(separator: " ").compactMap { Double($0) }
        return app.coordinate(withNormalizedOffset: CGVector(dx: n[0], dy: n[1]))
    }

    /// Whether these words are on the page, typed or said.
    private func shows(_ text: String) -> Bool {
        let said = text.trimmingCharacters(in: .whitespacesAndNewlines)
        return page().contains { $0.label.contains(said) || ($0.value as? String ?? "").contains(said) }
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
            var e = find(name, maybe ? 2 : 6, sure: !maybe)
            // The keyboard covers the foot of the page, and a long page runs on below it: moved up, as a finger would.
            for _ in 0..<(maybe ? 1 : 3) where e == nil && (!maybe || app.keyboards.count > 0) {
                app.swipeUp()
                usleep(700_000)
                e = find(name, 2, sure: !maybe)
            }
            if let e { press(e) } else { missing(name) }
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
        if let text = s.type.map(timed) {
            var keys = false
            for turn in 0..<3 {
                if let name = s.into {
                    if let e = find(name) { e.tap() } else if turn == 0 { missing(name) }
                    // From one box to another the keyboard stays up, and the page needs a moment to follow the finger.
                    usleep(900_000)
                }
                // A slow phone can show its keyboard and take it away again.
                keys = app.keyboards.firstMatch.waitForExistence(timeout: 12)
                if keys {
                    lesson()
                    keys = app.keyboards.count > 0
                }
                if keys || s.into == nil { break }
            }
            if keys {
                app.typeText(text)
            } else {
                // A simulated iPhone sometimes keeps its keyboard away though the box is ready for it: a picture says so.
                keep("no-keyboard-\(i)")
                let ready = app.descendants(matching: .any).matching(NSPredicate(format: "hasKeyboardFocus == true"))
                if ready.count > 0 { app.typeText(text) }
                if !shows(text) {
                    // On the first page the app is opened again, and asks for its keyboard afresh.
                    var box: XCUIElement?
                    if i < 4, let name = s.into {
                        app.terminate()
                        app.launch()
                        sleep(8)
                        allow()
                        box = find(name, 30)
                        box?.tap()
                    }
                    if box != nil && app.keyboards.firstMatch.waitForExistence(timeout: 30) {
                        app.typeText(text)
                    } else {
                        missing("a keyboard for " + text)
                    }
                }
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
        if let words = s.notice, !told(words, i) { missing(words) }
        if let icon = s.icon {
            let said = icon.components(separatedBy: "|")
            if said.count == 2, !offered(said[0], said[1], i) { missing(said[1]) }
        }
        if let look = s.look {
            XCUIDevice.shared.appearance = look == "light" ? .light : .dark
            sleep(2)
        }
        if let words = s.until {
            let end = Date().addingTimeInterval(240)
            var there = false
            while !there && Date() < end {
                there = shows(words)
                if !there {
                    allow()
                    usleep(500_000)
                }
            }
            if !there { missing(words) }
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
