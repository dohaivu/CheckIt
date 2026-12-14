//
//  NestedTemplateStore.swift
//  macosApp — local-only reusable nested subtrees.
//
//  Templates never touch Firestore or the shared database. A template is a
//  name, a rendered root preview, and a serialized subtree snapshot produced
//  by the shared Kotlin bridge; inserted copies are ordinary nested items and
//  follow the normal document sync rules afterwards.
//

import Foundation

struct NestedTemplate: Codable, Identifiable, Equatable {
    let id: String
    var name: String
    /// Plain rendered text of the template's root item, for the manager list.
    let preview: String
    let snapshotJSON: String

    init(id: String, name: String, preview: String = "", snapshotJSON: String) {
        self.id = id
        self.name = name
        self.preview = preview
        self.snapshotJSON = snapshotJSON
    }

    private enum CodingKeys: String, CodingKey {
        case id
        case name
        case preview
        case snapshotJSON
    }

    /// `preview` was added after the first local template format, so old
    /// files must keep decoding with an empty preview.
    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        name = try container.decode(String.self, forKey: .name)
        preview = try container.decodeIfPresent(String.self, forKey: .preview) ?? ""
        snapshotJSON = try container.decode(String.self, forKey: .snapshotJSON)
    }
}

private struct NestedTemplateFile: Codable {
    var version: Int = 1
    var templates: [NestedTemplate] = []
}

/// Reads and writes the single local template file atomically.
///
/// The file lives beside the other app-support data, not in the Room database.
/// Mutations are small enough to stay synchronous on the main thread.
final class NestedTemplateStore {
    private let fileURL: URL

    init(fileManager: FileManager = .default) {
        let support = fileManager.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        let directory = support.appendingPathComponent("CheckIt", isDirectory: true)
        fileURL = directory.appendingPathComponent("NestedTemplates.json")
    }

    func load() -> [NestedTemplate] {
        guard let data = try? Data(contentsOf: fileURL) else { return [] }
        do {
            return try JSONDecoder().decode(NestedTemplateFile.self, from: data).templates
        } catch {
            // A corrupt template file must never prevent the editor from
            // opening. Keep it aside for inspection and start empty.
            let backup = fileURL.deletingPathExtension().appendingPathExtension("corrupt.json")
            try? FileManager.default.removeItem(at: backup)
            try? FileManager.default.moveItem(at: fileURL, to: backup)
            return []
        }
    }

    func save(_ templates: [NestedTemplate]) throws {
        let directory = fileURL.deletingLastPathComponent()
        try FileManager.default.createDirectory(
            at: directory,
            withIntermediateDirectories: true
        )
        let data = try JSONEncoder().encode(
            NestedTemplateFile(version: 1, templates: templates)
        )
        try data.write(to: fileURL, options: .atomic)
    }
}
