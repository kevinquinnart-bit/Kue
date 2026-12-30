// v2026.12.30
import KueCode
import MapLibre
import UIKit

/// Every map on the page, by the name the page gave it.
private var maps: [String: GoMap] = [:]

/// The map, drawn by MapLibre, and London's map kept on the phone.
func openMap() {
    let kue = Kue.shared
    kue.door(name: "map.make") { said in
        let map = GoMap(name: said[0] as! String)
        map.setCenter(
            CLLocationCoordinate2D(latitude: said[1] as! Double, longitude: said[2] as! Double), zoomLevel: 13,
            animated: false)
        maps[map.name] = map
        return map
    }
    kue.door(name: "map.draw") { said in
        maps[said[0] as! String]?.want(
            look: said[1] as! String, lines: said[2] as! String, marks: said[3] as! String, me: said[4] as! String,
            all: said[5] as! [Double], centre: said[6] as! [Double], solid: said[7] as! Bool, dark: said[8] as! Bool)
        return nil
    }
    kue.door(name: "map.drop") { said in
        maps.removeValue(forKey: said[0] as! String)
        return nil
    }
    kue.door(name: "map.keep") { said in
        Kept.shared.keep(look: URL(string: said[0] as! String)!, on: said[1] as! Bool)
        return nil
    }
    kue.door(name: "map.forget") { _ in
        Kept.shared.forget()
        return nil
    }
}

final class GoMap: MLNMapView, MLNMapViewDelegate {
    private struct Want: Equatable {
        let lines: String
        let marks: String
        let me: String
        let all: [Double]
        let centre: [Double]
    }

    let name: String
    private var look = ""
    private var latest: Want?
    private var drawn: Want?
    /// The buildings are to stand up close in; on the dark map, in its own colours.
    private var solid = false
    private var dark = false
    /// It is leaning, as it is close in.
    private var close = false
    /// The page's lines and marks have just been fitted to the map.
    private var fitted = false
    /// The map is being put where the page wants it: nothing it passes on the way counts.
    private var settling = false

    init(name: String) {
        self.name = name
        super.init(frame: .zero, styleURL: nil)
        delegate = self
        allowsRotating = false
        allowsTilting = false
        logoView.isHidden = true
        compassView.isHidden = true
        let hold = UILongPressGestureRecognizer(target: self, action: #selector(held))
        addGestureRecognizer(hold)
    }

    required init?(coder: NSCoder) { nil }

    @objc private func held(_ press: UILongPressGestureRecognizer) {
        guard press.state == .began else { return }
        let at = convert(press.location(in: self), toCoordinateFrom: self)
        Kue.shared.tell(name: "map.hold." + name, what: [String(at.latitude), String(at.longitude)])
    }

    func want(
        look: String, lines: String, marks: String, me: String, all: [Double], centre: [Double], solid: Bool, dark: Bool
    ) {
        self.solid = solid
        self.dark = dark
        allowsTilting = solid
        latest = Want(lines: lines, marks: marks, me: me, all: all, centre: centre)
        guard !look.isEmpty else { return }
        if look != self.look {
            self.look = look
            drawn = nil
            styleURL = URL(string: look)
        } else if let style {
            stand(style)
            draw(style)
            lean()
        }
    }

    func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
        drawn = nil
        stand(style)
        draw(style)
    }

    /// As the map comes to rest.
    func mapView(_ mapView: MLNMapView, regionDidChangeAnimated animated: Bool) {
        DispatchQueue.main.async { self.lean() }
    }

    private static let buildings = "kue-buildings"
    /// Close enough in for the buildings to be worth standing up, and far enough out to lie flat again; the map has no
    /// single buildings further out than that.
    private static let near = 14.3
    private static let far = 14.0

    /// Puts the buildings on the map, under the names and the page's own lines, as tall as OpenStreetMap has them, not
    /// yet to be seen. The light map brings its own.
    private func stand(_ style: MLNStyle) {
        guard solid, !style.layers.contains(where: { $0 is MLNFillExtrusionStyleLayer }) else { return }
        let flats = style.layers.compactMap { $0 as? MLNFillStyleLayer }
        guard let flat = flats.first(where: { $0.sourceLayerIdentifier == "building" }),
            let id = flat.sourceIdentifier, let from = style.source(withIdentifier: id)
        else { return }
        let tall = MLNFillExtrusionStyleLayer(identifier: GoMap.buildings, source: from)
        tall.sourceLayerIdentifier = "building"
        tall.minimumZoomLevel = Float(GoMap.far)
        let height: [Any] = ["coalesce", ["get", "render_height"], 5]
        // A tall one is lighter, so that a tower stands out from the houses round it.
        tall.fillExtrusionColor = NSExpression(
            mglJSONObject: [
                "interpolate", ["linear"], height, 0, dark ? "#263A64" : "#DDE1E8", 60, dark ? "#4E68A2" : "#B4BECF",
            ] as [Any])
        tall.fillExtrusionHeight = NSExpression(mglJSONObject: height)
        tall.fillExtrusionBase = NSExpression(mglJSONObject: ["coalesce", ["get", "render_min_height"], 0] as [Any])
        tall.fillExtrusionOpacity = NSExpression(forConstantValue: 0)
        // Over every road and piece of ground, or those would be painted across the walls.
        let ground = style.layers.last {
            ($0 is MLNFillStyleLayer || $0 is MLNLineStyleLayer) && !$0.identifier.hasPrefix("kue-")
        }
        style.insertLayer(tall, above: ground ?? flat)
    }

    /// Stands the buildings up, or takes them away: from straight above they would only hide the streets.
    private func show(_ up: Bool) {
        let layer = style?.layer(withIdentifier: GoMap.buildings) as? MLNFillExtrusionStyleLayer
        layer?.fillExtrusionOpacity = NSExpression(forConstantValue: up ? 0.85 : 0)
    }

    /// As the map comes to rest close in, it leans back so the buildings stand up; as it goes far out again it lies
    /// flat. In between it stays as it was, and so does a map tilted by hand.
    private func lean(atOnce: Bool = false) {
        // Not until the page's own places are on it: before that it is only on its way there.
        guard drawn != nil, sized, !settling else { return }
        let at = zoomLevel
        let now = solid && at >= (close ? GoMap.far : GoMap.near)
        guard now != close else { return }
        close = now
        show(now)
        // Leaning brings the near corners in, so what was fitted to the map is seen from a little further back.
        let zoom = now && fitted ? max(at - 0.35, GoMap.far + 0.05) : at
        fitted = false
        turn(to: now ? 50 : 0, zoom: zoom, atOnce: atOnce || UIAccessibility.isReduceMotionEnabled)
    }

    private func turn(to pitch: CGFloat, zoom: Double, atOnce: Bool) {
        let to = camera
        to.pitch = pitch
        to.altitude = MLNAltitudeForZoomLevel(zoom, pitch, to.centerCoordinate.latitude, bounds.size)
        if atOnce {
            setCamera(to, animated: false)
        } else {
            setCamera(to, withDuration: 0.45, animationTimingFunction: CAMediaTimingFunction(name: .easeInEaseOut))
        }
    }

    /// Puts what the page wants in view, and leans the map as it was.
    private func settle(_ w: Want) {
        let leaning = close
        settling = true
        // Fitted from straight above, whether it leans or was on its way there: what is in view depends on it.
        if camera.pitch > 0 { turn(to: 0, zoom: zoomLevel, atOnce: true) }
        fitted = look(at: w)
        close = false
        settling = false
        lean(atOnce: leaning)
        show(close)
    }

    private func shape(_ words: String) -> MLNShape? {
        try? MLNShape(data: Data(words.utf8), encoding: String.Encoding.utf8.rawValue)
    }

    private func source(_ style: MLNStyle, _ id: String, _ words: String) -> MLNShapeSource {
        if let old = style.source(withIdentifier: id) as? MLNShapeSource {
            old.shape = shape(words)
            return old
        }
        let new = MLNShapeSource(identifier: id, shape: shape(words), options: nil)
        style.addSource(new)
        return new
    }

    private func draw(_ style: MLNStyle) {
        guard let w = latest, w != drawn else { return }
        drawn = w
        let lines = source(style, "kue-lines", w.lines)
        let marks = source(style, "kue-marks", w.marks)
        let me = source(style, "kue-me", w.me)
        if style.layer(withIdentifier: "kue-lines-solid") == nil {
            let own = NSExpression(format: "CAST(c, 'UIColor')")
            let solid = MLNLineStyleLayer(identifier: "kue-lines-solid", source: lines)
            solid.predicate = NSPredicate(format: "d == 0")
            solid.lineColor = own
            solid.lineWidth = NSExpression(forConstantValue: 5)
            solid.lineCap = NSExpression(forConstantValue: "round")
            solid.lineJoin = NSExpression(forConstantValue: "round")
            style.addLayer(solid)
            let dashed = MLNLineStyleLayer(identifier: "kue-lines-dashed", source: lines)
            dashed.predicate = NSPredicate(format: "d == 1")
            dashed.lineColor = own
            dashed.lineWidth = NSExpression(forConstantValue: 4)
            dashed.lineDashPattern = NSExpression(forConstantValue: [0.1, 1.8])
            dashed.lineCap = NSExpression(forConstantValue: "round")
            style.addLayer(dashed)
            let spots = MLNCircleStyleLayer(identifier: "kue-marks", source: marks)
            spots.circleColor = own
            spots.circleRadius = NSExpression(forKeyPath: "r")
            spots.circleStrokeColor = NSExpression(forConstantValue: UIColor(red: 0.055, green: 0.086, blue: 0.149, alpha: 1))
            spots.circleStrokeWidth = NSExpression(forConstantValue: 2)
            style.addLayer(spots)
            let here = MLNCircleStyleLayer(identifier: "kue-me", source: me)
            here.circleColor = NSExpression(forConstantValue: UIColor(red: 0.361, green: 0.808, blue: 1, alpha: 1))
            here.circleRadius = NSExpression(forConstantValue: 8)
            here.circleStrokeColor = NSExpression(forConstantValue: UIColor.white)
            here.circleStrokeWidth = NSExpression(forConstantValue: 3)
            style.addLayer(here)
        }
        settle(w)
    }

    /// Everything drawn in view; else the centre asked for; else where you are. True when there was more than one
    /// place to fit in.
    private func look(at w: Want) -> Bool {
        let spots = stride(from: 0, to: w.all.count - 1, by: 2).map {
            CLLocationCoordinate2D(latitude: w.all[$0], longitude: w.all[$0 + 1])
        }
        if spots.count >= 2, bounds.width > 80, bounds.height > 80 {
            let south = spots.map(\.latitude).min()!
            let north = spots.map(\.latitude).max()!
            let west = spots.map(\.longitude).min()!
            let east = spots.map(\.longitude).max()!
            let box = MLNCoordinateBounds(
                sw: CLLocationCoordinate2D(latitude: south, longitude: west),
                ne: CLLocationCoordinate2D(latitude: north, longitude: east))
            setVisibleCoordinateBounds(
                box, edgePadding: UIEdgeInsets(top: 30, left: 30, bottom: 30, right: 30), animated: false,
                completionHandler: nil)
            if zoomLevel > 17 { setZoomLevel(16, animated: false) }
            return true
        }
        if w.centre.count == 2 {
            setCenter(
                CLLocationCoordinate2D(latitude: w.centre[0], longitude: w.centre[1]), zoomLevel: 15, animated: false)
        }
        return false
    }

    /// The map is given its size after it is made: what was asked for is then looked at again.
    private var sized = false

    override func layoutSubviews() {
        super.layoutSubviews()
        guard !sized, bounds.width > 80, bounds.height > 80 else { return }
        sized = true
        if let drawn { settle(drawn) }
    }
}

/// London's map, kept on the phone by MapLibre.
final class Kept: NSObject {
    static let shared = Kept()
    private let store = MLNOfflineStorage.shared
    private var on = false
    private var tries = 0

    private override init() {
        super.init()
        let hear = NotificationCenter.default
        hear.addObserver(self, selector: #selector(moved), name: .MLNOfflinePackProgressChanged, object: nil)
        hear.addObserver(self, selector: #selector(wrong), name: .MLNOfflinePackError, object: nil)
        hear.addObserver(self, selector: #selector(full), name: .MLNOfflinePackMaximumMapboxTilesReached, object: nil)
    }

    func keep(look: URL, on: Bool) {
        self.on = on
        // The kept maps are read from the phone just after opening.
        guard let packs = store.packs else {
            tries += 1
            if tries < 40 {
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) { self.keep(look: look, on: self.on) }
            }
            return
        }
        if let pack = packs.first {
            tell(pack)
            on ? pack.resume() : pack.suspend()
            pack.requestProgress()
            return
        }
        guard on else { return }
        // Greater London and a little round it.
        let box = MLNCoordinateBounds(
            sw: CLLocationCoordinate2D(latitude: 51.26, longitude: -0.56),
            ne: CLLocationCoordinate2D(latitude: 51.72, longitude: 0.36))
        let region = MLNTilePyramidOfflineRegion(styleURL: look, bounds: box, fromZoomLevel: 0, toZoomLevel: 14)
        store.addPack(for: region, withContext: Data("london".utf8)) { pack, error in
            if let error { Kue.shared.tell(name: "map.trouble", what: [error.localizedDescription, ""]) }
            if self.on { pack?.resume() }
        }
    }

    private func tell(_ pack: MLNOfflinePack) {
        let p = pack.progress
        Kue.shared.tell(
            name: "map.kept",
            what: [
                String(p.countOfResourcesCompleted), String(p.countOfResourcesExpected),
                String(p.countOfBytesCompleted), pack.state == .complete ? "done" : "",
            ])
    }

    @objc private func moved(_ said: Notification) {
        guard let pack = said.object as? MLNOfflinePack else { return }
        tell(pack)
    }

    @objc private func wrong(_ said: Notification) {
        let error = said.userInfo?[MLNOfflinePackUserInfoKey.error.rawValue] as? NSError
        Kue.shared.tell(name: "map.trouble", what: [error?.localizedDescription ?? "", ""])
    }

    @objc private func full(_ said: Notification) {
        Kue.shared.tell(name: "map.trouble", what: ["too many pieces", "full"])
    }

    func forget() {
        guard let pack = store.packs?.first else {
            Kue.shared.tell(name: "map.gone", what: [])
            return
        }
        pack.suspend()
        store.removePack(pack) { error in
            Kue.shared.tell(name: "map.gone", what: error.map { [$0.localizedDescription] } ?? [])
        }
    }
}
