// v2026.12.25
import KueCode
import MobileVLCKit
import UIKit

/// Films and channels of the kinds the iPhone's own player can't read, played by VLC, by the name the app gave each.
private var films: [String: Film] = [:]

private func lines(_ of: Any?) -> [String] {
    (of as? String ?? "").split(separator: "\n").map(String.init)
}

func openFilms() {
    let kue = Kue.shared
    kue.door(name: "film.make") { said in
        let film = Film(name: said[0] as! String, options: lines(said[1]))
        films[film.name] = film
        return film.view
    }
    kue.door(name: "film.load") { said in
        films[said[0] as! String]?.load(said[1] as! String, lines(said[2]))
        return nil
    }
    kue.door(name: "film.do") { said in
        films[said[0] as! String]?.act(said[1] as! String, said[2] as! String)
        return nil
    }
    kue.door(name: "film.now") { said in films[said[0] as! String]?.now() }
    kue.door(name: "film.tracks") { said in films[said[0] as! String]?.tracks() }
    kue.door(name: "film.drop") { said in
        films.removeValue(forKey: said[0] as! String)?.close()
        return nil
    }
}

/// Where the picture goes. It says when its size changes, as a stretched picture has to be told the new one.
private final class Stage: UIView {
    var changed: (() -> Void)?

    override func layoutSubviews() {
        super.layoutSubviews()
        changed?()
    }
}

final class Film: NSObject, VLCMediaPlayerDelegate {
    let name: String
    private let stage = Stage()
    private let player: VLCMediaPlayer
    private var shape = "fit"
    private var last = VLCMediaPlayerState.stopped

    var view: UIView { stage }

    init(name: String, options: [String]) {
        self.name = name
        player = options.isEmpty ? VLCMediaPlayer() : VLCMediaPlayer(options: options)
        super.init()
        stage.backgroundColor = .black
        stage.isUserInteractionEnabled = false
        stage.changed = { [weak self] in self?.fit() }
        player.drawable = stage
        player.delegate = self
    }

    func load(_ address: String, _ options: [String]) {
        guard let url = URL(string: address) else {
            Kue.shared.tell(name: "film." + name, what: ["error"])
            return
        }
        let media = VLCMedia(url: url)
        for o in options { media.addOption(o) }
        last = .opening
        player.media = media
    }

    func act(_ what: String, _ with: String) {
        let n = Double(with) ?? 0
        switch what {
        case "play": player.play()
        case "pause": if player.canPause { player.pause() }
        case "stop": player.stop()
        case "seek": player.time = VLCTime(int: Int32(n))
        case "speed": player.rate = Float(n)
        case "volume": player.audio?.volume = Int32(n)
        case "sound": player.currentAudioTrackIndex = Int32(n)
        case "words": player.currentVideoSubTitleIndex = Int32(n)
        case "soundDelay": player.currentAudioPlaybackDelay = Int(n)
        case "wordsDelay": player.currentVideoSubTitleDelay = Int(n)
        case "file": if let url = URL(string: with) { player.addPlaybackSlave(url, type: .subtitle, enforce: true) }
        case "shape":
            shape = with
            fit()
        default: break
        }
    }

    /// Whole ("fit"), filling the space with its shape changed ("stretch"), or filling it with its edges cut ("zoom").
    private func fit() {
        let size = stage.bounds.size
        guard size.width > 0, size.height > 0 else { return }
        let ratio = "\(Int(size.width)):\(Int(size.height))"
        ratio.withCString { of in
            let p = UnsafeMutablePointer(mutating: of)
            player.videoAspectRatio = shape == "stretch" ? p : nil
            player.videoCropGeometry = shape == "zoom" ? p : nil
        }
    }

    /// How it goes, in one line: its state, where it is and how long it is, its size, and the pictures and sounds so far.
    func now() -> String {
        let state: String
        switch last {
        case .error: state = "error"
        case .ended: state = "ended"
        case .paused: state = "paused"
        case .stopped: state = "stopped"
        case .opening: state = "opening"
        default: state = player.isPlaying ? "playing" : "waiting"
        }
        let media = player.media
        let size = player.videoSize
        let all: [Any] = [
            state, player.time.intValue, media?.length.intValue ?? 0, Int(size.width), Int(size.height),
            media?.numberOfDisplayedPictures ?? 0, media?.numberOfPlayedAudioBuffers ?? 0,
        ]
        return all.map { "\($0)" }.joined(separator: "|")
    }

    /// Each picture, sound and lot of words it has, one to a line: kind, number, whether it is on, name, language, kind of
    /// code, width, height, pictures a second, channels.
    func tracks() -> String {
        var out: [String] = []
        let known = (player.media?.tracksInformation ?? []).compactMap { $0 as? [String: Any] }
        func about(_ id: Int) -> [String: Any] {
            known.first { ($0[VLCMediaTracksInformationId] as? NSNumber)?.intValue == id } ?? [:]
        }
        func add(_ kind: String, _ id: Int, _ on: Bool, _ name: String, _ d: [String: Any]) {
            let code = (d[VLCMediaTracksInformationCodec] as? NSNumber)?.uint32Value ?? 0
            let word = String(bytes: (0..<4).map { UInt8((code >> (8 * $0)) & 0xFF) }, encoding: .ascii) ?? ""
            func n(_ key: String) -> Double { (d[key] as? NSNumber)?.doubleValue ?? 0 }
            let under = n(VLCMediaTracksInformationFrameRateDenominator)
            let rate = under > 0 ? n(VLCMediaTracksInformationFrameRate) / under : 0
            out.append(
                [
                    kind, "\(id)", on ? "1" : "0", name.replacingOccurrences(of: "\t", with: " "),
                    d[VLCMediaTracksInformationLanguage] as? String ?? "", word.trimmingCharacters(in: .controlCharacters),
                    "\(Int(n(VLCMediaTracksInformationVideoWidth)))", "\(Int(n(VLCMediaTracksInformationVideoHeight)))",
                    "\(rate)", "\(Int(n(VLCMediaTracksInformationAudioChannelsNumber)))",
                ].joined(separator: "\t"))
        }
        for d in known where d[VLCMediaTracksInformationType] as? String == VLCMediaTracksInformationTypeVideo {
            add("picture", (d[VLCMediaTracksInformationId] as? NSNumber)?.intValue ?? 0, true, "", d)
        }
        func each(_ kind: String, _ ids: [Any], _ names: [Any], _ now: Int32) {
            for (i, id) in ids.enumerated() {
                let id = (id as? NSNumber)?.intValue ?? -1
                if id < 0 { continue }
                add(kind, id, id == Int(now), i < names.count ? "\(names[i])" : "", about(id))
            }
        }
        each("sound", player.audioTrackIndexes, player.audioTrackNames, player.currentAudioTrackIndex)
        each("words", player.videoSubTitlesIndexes, player.videoSubTitlesNames, player.currentVideoSubTitleIndex)
        return out.joined(separator: "\n")
    }

    func close() {
        player.delegate = nil
        player.stop()
        player.drawable = nil
        stage.removeFromSuperview()
    }

    func mediaPlayerStateChanged(_ notification: Notification) {
        last = player.state
        if last == .error || last == .ended {
            Kue.shared.tell(name: "film." + name, what: [last == .error ? "error" : "ended"])
        }
    }
}
