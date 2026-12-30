// v2026.12.30
import Foundation
import KueCode

// The iPhone's own library for packed files (RAR, 7z, tar), whose words of its own are only told in C.
@_silgen_name("archive_read_new") private func archiveNew() -> OpaquePointer?
@_silgen_name("archive_read_support_filter_all") private func archiveFilters(_ a: OpaquePointer) -> Int32
@_silgen_name("archive_read_support_format_all") private func archiveFormats(_ a: OpaquePointer) -> Int32
@_silgen_name("archive_read_open_filename")
private func archiveOpen(_ a: OpaquePointer, _ path: UnsafePointer<CChar>, _ block: Int) -> Int32
@_silgen_name("archive_read_next_header")
private func archiveNext(_ a: OpaquePointer, _ entry: UnsafeMutablePointer<OpaquePointer?>) -> Int32
@_silgen_name("archive_entry_pathname") private func entryName(_ e: OpaquePointer) -> UnsafePointer<CChar>?
@_silgen_name("archive_entry_pathname_utf8") private func entryNameUtf8(_ e: OpaquePointer) -> UnsafePointer<CChar>?
@_silgen_name("archive_read_data_into_fd") private func archiveInto(_ a: OpaquePointer, _ fd: Int32) -> Int32
@_silgen_name("archive_read_free") private func archiveFree(_ a: OpaquePointer) -> Int32

/// Says "unpack", with a packed file, a folder and the file endings wanted, answers "name\tthe file it is in now" for
/// each found. What was taken out before a fault in the file is kept.
func openUnpack() {
    Kue.shared.door(name: "unpack") { said in
        unpack(said[0] as! String, to: said[1] as! String, only: (said[2] as! String).components(separatedBy: ","))
    }
}

private func unpack(_ path: String, to folder: String, only endings: [String]) -> [String] {
    guard let a = archiveNew() else { return [] }
    defer { _ = archiveFree(a) }
    _ = archiveFilters(a)
    _ = archiveFormats(a)
    guard archiveOpen(a, path, 65_536) == 0 else { return [] }
    var out: [String] = []
    var entry: OpaquePointer?
    // Below -20 the file can't be gone on with; above it a header was read, with or without a warning.
    while case let now = archiveNext(a, &entry), now == 0 || now == -20 {
        guard let e = entry else { break }
        let name =
            entryNameUtf8(e).flatMap { String(validatingUTF8: $0) }
            ?? entryName(e).map { String(decoding: UnsafeBufferPointer(start: $0, count: strlen($0)).map { UInt8(bitPattern: $0) }, as: UTF8.self) }
        let ending = name?.components(separatedBy: ".").last?.lowercased() ?? ""
        guard let name, endings.contains(ending), !name.contains("__MACOSX") else { continue }
        let kept = String(format: "%05d.", out.count) + ending
        let fd = open(folder + "/" + kept, O_CREAT | O_TRUNC | O_WRONLY, 0o600)
        guard fd >= 0 else { break }
        let done = archiveInto(a, fd)
        close(fd)
        if done < -20 {
            unlink(folder + "/" + kept)
            break
        }
        out.append(name + "\t" + kept)
    }
    return out
}
