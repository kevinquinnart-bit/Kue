// v2026.12.31
import BackgroundTasks
import KueCode
import UIKit

/// The iPhone's side of every Kue app: it opens the app's page and passes on what the phone says.
@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    private static let work = (Bundle.main.bundleIdentifier ?? "") + ".work"

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        openDoors()
        // Going before this is over, or the tap on a notice that opened the app is not told of.
        Kue.shared.wake()
        BGTaskScheduler.shared.register(forTaskWithIdentifier: Self.work, using: .main) { task in
            var over = false
            let end = { (done: Bool) in
                if !over { task.setTaskCompleted(success: done) }
                over = true
            }
            task.expirationHandler = { end(false) }
            Kue.shared.wake()
            Kue.shared.work { DispatchQueue.main.async { end(true) } }
            Self.plan()
        }
        return true
    }

    /// Asks the phone for a moment to work once the next work is due.
    static func plan() {
        let wait = Kue.shared.nextWork()
        guard wait >= 0 else { return }
        let ask = BGAppRefreshTaskRequest(identifier: work)
        ask.earliestBeginDate = Date(timeIntervalSinceNow: max(wait, 900))
        try? BGTaskScheduler.shared.submit(ask)
    }
}

final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?
    private var cover: UIView?

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions) {
        guard let scene = scene as? UIWindowScene else { return }
        let window = UIWindow(windowScene: scene)
        window.backgroundColor = UIColor(named: "Page")
        window.rootViewController = PageController()
        window.makeKeyAndVisible()
        self.window = window
        open(options.urlContexts)
        if let item = options.shortcutItem { held(item) }
    }

    func scene(_ scene: UIScene, openURLContexts contexts: Set<UIOpenURLContext>) {
        open(contexts)
    }

    func windowScene(
        _ windowScene: UIWindowScene, performActionFor item: UIApplicationShortcutItem,
        completionHandler: @escaping (Bool) -> Void
    ) {
        held(item)
        completionHandler(true)
    }

    /// One of the things the app's icon offers when it is held.
    private func held(_ item: UIApplicationShortcutItem) {
        var what: [String: String] = [:]
        for (name, value) in item.userInfo ?? [:] { what[name] = value as? String }
        Kue.shared.held(what: what)
    }

    private func open(_ contexts: Set<UIOpenURLContext>) {
        for c in contexts { Kue.shared.link(address: c.url.absoluteString) }
    }

    func windowScene(
        _ windowScene: UIWindowScene, didUpdate before: UICoordinateSpace,
        interfaceOrientation: UIInterfaceOrientation, traitCollection: UITraitCollection
    ) {
        Kue.shared.look()
    }

    func sceneDidBecomeActive(_ scene: UIScene) {
        cover?.removeFromSuperview()
        cover = nil
        Kue.shared.forward()
    }

    /// The app switcher shows a picture of the page: a private one is covered first.
    func sceneWillResignActive(_ scene: UIScene) {
        guard Kue.shared.hides(), let window, cover == nil else { return }
        let over = UIView(frame: window.bounds)
        over.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        over.backgroundColor = UIColor(named: "Page")
        window.addSubview(over)
        cover = over
    }

    func sceneDidEnterBackground(_ scene: UIScene) {
        Kue.shared.back()
        AppDelegate.plan()
    }
}

/// Holds the app's page, and hears a swipe in from the left edge as "back".
final class PageController: UIViewController, UIGestureRecognizerDelegate {
    private let page = Kue.shared.page()

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor(named: "Page")
        addChild(page)
        page.view.frame = view.bounds
        page.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(page.view)
        page.didMove(toParent: self)
        let told = #selector(shown(_:))
        NotificationCenter.default.addObserver(self, selector: told, name: UIWindow.didBecomeVisibleNotification, object: nil)
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        listen(view.window)
    }

    @objc private func shown(_ note: Notification) { listen(note.object as? UIWindow) }

    /// Each window hears the swipe for itself: a pop-up or a page over this one is not in this page's own view.
    private func listen(_ window: UIWindow?) {
        guard let window, let mine = view.window, window.windowScene === mine.windowScene else { return }
        let kind = String(describing: type(of: window))
        if kind.contains("Keyboard") || kind.contains("TextEffects") { return }
        if window.gestureRecognizers?.contains(where: { $0.delegate === self }) == true { return }
        Kue.shared.dress()
        let swipe = UIScreenEdgePanGestureRecognizer(target: self, action: #selector(swiped))
        swipe.edges = .left
        swipe.delegate = self
        window.addGestureRecognizer(swipe)
        Self.note("listening on \(kind)")
    }

    override var childForStatusBarStyle: UIViewController? { nil }

    override var childForStatusBarHidden: UIViewController? { nil }

    override var childForHomeIndicatorAutoHidden: UIViewController? { nil }

    override var prefersStatusBarHidden: Bool { !Kue.shared.bars() }

    override var prefersHomeIndicatorAutoHidden: Bool { !Kue.shared.bars() }

    override var preferredStatusBarStyle: UIStatusBarStyle {
        traitCollection.userInterfaceStyle == .dark ? .lightContent : .darkContent
    }

    /// Said in the phone's log while the app is being checked.
    private static func note(_ what: String) {
        if UserDefaults.standard.bool(forKey: "kueChecks") { NSLog("KueBack: %@", what) }
    }

    func gestureRecognizerShouldBegin(_ gesture: UIGestureRecognizer) -> Bool {
        Self.note("may begin: \(Kue.shared.canGoBack())")
        return Kue.shared.canGoBack()
    }

    /// The page below has an edge swipe of its own, which waits for this one.
    func gestureRecognizer(_ gesture: UIGestureRecognizer, shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool {
        other is UIScreenEdgePanGestureRecognizer
    }

    @objc private func swiped(_ gesture: UIScreenEdgePanGestureRecognizer) {
        guard gesture.state == .ended else { return }
        Self.note("swiped \(gesture.translation(in: gesture.view).x)")
        if gesture.translation(in: gesture.view).x > 60 || gesture.velocity(in: gesture.view).x > 400 { _ = Kue.shared.swipedBack() }
    }
}
