//
//  NestedFirestoreSync.swift
//  appleApp
//
//  Manual Firestore sync for nested lists on macOS, mirroring
//  FirestoreNestedSyncManager.android.kt: one open document (syncNow)
//  plus the document list (syncDocumentsNow).
//
//  Offline-first: every mutation is already in Room. Sync pulls remote
//  state with last-write-wins on updatedAtMillis (watermarked for open
//  document items) first, pushes remaining dirty rows second, reconciles
//  rows deleted elsewhere, then purges uploaded tombstones after the shared
//  retention window. An account switch re-dirties live rows so they upload
//  to the new collection.
//
//  Unlike QuickNote there are no automatic triggers (no debounce, no
//  reconnect or edit hooks): the UI calls syncNow from a sync button.
//  Failures surface through uiState; the app stays fully usable offline.
//
//  Room access goes through NestedSyncBridge so the document mapping
//  (NestedSyncDocument), sync topology (NestedSyncConfig), and merge rules
//  stay single-sourced in shared Kotlin.
//
//  Tags are one-way Android -> macOS and sync independently from documents:
//  the tag button force-pulls the cloud tag set through TagSyncBridge and
//  never pushes tags. Android is the only tag writer.
//

import Foundation
import Combine
import Network
import Shared
import FirebaseAuth
import FirebaseCore
import FirebaseFirestore

/// Compact sync state for the nested editor, mirroring NestedSyncState.
struct NestedSyncUiState {
    enum Status { case idle, syncing, synced, offline, error }
    enum Operation { case sync, listSync, forcePush, forcePull }
    var status: Status = .idle
    var documentId: String?
    var lastSyncedAt: Date?
    var message: String?
    var operation: Operation = .sync
}

/// Compact state for the standalone read-only tag mirror.
struct TagSyncUiState {
    enum Status { case idle, syncing, synced, offline, error }
    var status: Status = .idle
    var lastSyncedAt: Date?
    var message: String?
}

@MainActor
final class NestedFirestoreSync: ObservableObject {
    static let shared = NestedFirestoreSync()

    private static let config = NestedSyncConfig.shared
    // Firestore field carrying the LWW clock (NestedSyncDocument).
    private static let updatedAtField = "updatedAtMillis"

    private static let lastSyncedDocsKey = "nested.lastSyncedDocsMillis"
    private static let lastUidKey = "nested.lastUid"
    private static let snapshotKeep = 3

    private static func lastSyncedAtKey(_ documentId: String) -> String {
        "nested.lastSyncedAtMillis.\(documentId)"
    }

    @Published private(set) var uiState = NestedSyncUiState()
    @Published private(set) var tagUiState = TagSyncUiState()

    private let monitor = NWPathMonitor()
    private let monitorQueue = DispatchQueue(label: "checkit.nested-sync.network")
    private var online = true
    private var isSyncing = false
    private var isTagSyncing = false
    private var started = false

    private func bridge() -> NestedSyncBridge {
        NestedAppleBridge.shared.ensureKoin()
        return NestedAppleBridge.shared.syncBridge()
    }

    private func tagBridge() -> TagSyncBridge {
        NestedAppleBridge.shared.ensureKoin()
        return NestedAppleBridge.shared.tagSyncBridge()
    }

    // MARK: - Lifecycle

    func start() {
        guard !started else { return }
        started = true
        monitor.pathUpdateHandler = { [weak self] path in
            Task { @MainActor [weak self] in
                self?.online = path.status == .satisfied
                if path.status != .satisfied {
                    self?.uiState.status = .offline
                }
            }
        }
        monitor.start(queue: monitorQueue)
    }

    /// Immediate sync of the open document — the sync button entry point.
    /// Performs a full pull/reconcile when explicitly requested by user tap.
    func syncNow(documentId: String) {
        guard !documentId.isEmpty else { return }
        Task { await sync(documentId: documentId, isFullPull: true, operation: .sync) }
    }

    /// Force-pulls the read-only tag mirror. Independent from document sync.
    func syncTagsNow() {
        Task { await syncTags() }
    }

    // MARK: - Tag sync

    private func syncTags() async {
        guard !isTagSyncing else { return }
        isTagSyncing = true
        defer { isTagSyncing = false }

        online = monitor.currentPath.status == .satisfied
        guard isFirebaseConfigured() else {
            tagUiState = TagSyncUiState(
                status: .error,
                lastSyncedAt: tagUiState.lastSyncedAt,
                message: "Firebase not configured. Add GoogleService-Info.plist."
            )
            return
        }
        guard online else {
            tagUiState = TagSyncUiState(status: .offline, lastSyncedAt: tagUiState.lastSyncedAt)
            return
        }

        tagUiState = TagSyncUiState(status: .syncing, lastSyncedAt: tagUiState.lastSyncedAt)
        do {
            guard let userId = try await ensureUserId() else {
                tagUiState = TagSyncUiState(
                    status: .error,
                    lastSyncedAt: tagUiState.lastSyncedAt,
                    message: "Sign-in failed. Try again."
                )
                return
            }
            let db = Firestore.firestore(database: Self.config.DATABASE_ID)
            let pulled = try await pullTags(db: db, userId: userId)
            let tagWord = pulled == 1 ? "tag" : "tags"
            tagUiState = TagSyncUiState(
                status: .synced,
                lastSyncedAt: Date(),
                message: "Synced \(pulled) \(tagWord)"
            )
            print("[TagSync] pulled=\(pulled)")
        } catch {
            let message = !online
                ? "You're offline. Changes are saved on this device."
                : "Tag sync failed (\(error.localizedDescription)). Try again."
            tagUiState = TagSyncUiState(
                status: .error,
                lastSyncedAt: tagUiState.lastSyncedAt,
                message: message
            )
            print("[TagSync] \(message)")
        }
    }

    // MARK: - Sync

    func sync(
        documentId: String,
        isFullPull: Bool = false,
        operation: NestedSyncUiState.Operation = .sync
    ) async {
        guard !isSyncing else { return }
        isSyncing = true
        defer { isSyncing = false }

        await writePreSyncSnapshot(documentId: documentId)
        guard let prepared = await prepareSync(documentId: documentId, operation: operation) else { return }
        let (userId, db) = prepared
        do {
            print("[NestedSync] started uid=\(userId) doc=\(documentId) (isFullPull=\(isFullPull))")
            let docRef = db.collection(Self.config.USERS_COLLECTION).document(userId)
                .collection(Self.config.DOCUMENTS_COLLECTION).document(documentId)
            let itemsRef = docRef.collection(Self.config.ITEMS_COLLECTION)

            // PULL & MERGE FIRST:
            // Pull document header plus item updates (watermarked if incremental, full if initial/manual).
            var applied = 0
            var reconciled = 0
            let pullStart = Self.nowMillis()
            let lastSynced = isFullPull ? 0 : Int64(UserDefaults.standard.double(forKey: Self.lastSyncedAtKey(documentId)))

            let docSnapshot = try await docRef.getDocument()
            if docSnapshot.exists {
                if let data = docSnapshot.data(),
                   let json = Self.jsonString(for: data, documentId: docSnapshot.documentID),
                   try await bridgeApplyRemoteDocument(json: json) {
                    applied += 1
                }
            } else if try await bridgeReconcileDocumentMissing(documentId: documentId, now: pullStart) {
                reconciled += 1
            }

            // Watermarked item query for performance & read cost savings:
            // Full query on initial sync or manual refresh; incremental query for subsequent runs.
            let itemQuery = (lastSynced == 0)
                ? itemsRef
                : itemsRef.whereField(Self.updatedAtField, isGreaterThan: lastSynced - Self.config.PULL_OVERLAP_MILLIS)
            let snapshot = try await itemQuery.getDocuments()
            var itemJsons: [String] = []
            for doc in snapshot.documents {
                guard let json = Self.jsonString(for: doc.data(), documentId: doc.documentID) else { continue }
                itemJsons.append(json)
            }

            // Batch apply orders parents before children so the self-FK can never fail on first pulls.
            applied += try await bridgeApplyRemoteItems(jsons: itemJsons)

            // Reconcile missing items only on full pulls when we have the complete remote item set.
            if lastSynced == 0 {
                let itemIds = itemJsons.compactMap { Self.documentDict(json: $0)?["id"] as? String }
                reconciled += try await bridgeReconcileMissingItems(documentId: documentId, remoteIds: itemIds, now: pullStart)
            }

            // PUSH REMAINING DIRTY SECOND:
            // The open document row (if still dirty), then dirty items (batched).
            var pushed = 0
            if let json = try await bridgeDirtyDocumentJson(documentId: documentId),
               let map = Self.documentDict(json: json) {
                try await docRef.setData(map)
                pushed += 1
                let maxUpdated = (map[Self.updatedAtField] as? NSNumber)?.int64Value ?? 0
                try await bridgeMarkDocumentClean(id: documentId, maxUpdatedAt: maxUpdated)
            }
            pushed += try await pushAllDirtyItems(db: db, userId: userId)

            // PURGE TOMBSTONES LAST:
            // Uploaded item tombstones, then the document tombstone.
            let purgeCutoff = pullStart - QuickNoteRules.shared.PURGE_AFTER_MILLIS
            let purgedItems = await purgeItems(itemsRef: itemsRef, documentId: documentId, cutoff: purgeCutoff)
            let purgedDoc = await purgeDocument(docRef: docRef, documentId: documentId, cutoff: purgeCutoff)
            let purged = purgedItems + purgedDoc

            UserDefaults.standard.set(Double(pullStart), forKey: Self.lastSyncedAtKey(documentId))
            uiState = NestedSyncUiState(
                status: .synced,
                documentId: documentId,
                lastSyncedAt: Date(timeIntervalSince1970: Double(pullStart) / 1000.0),
                operation: operation
            )
            print("[NestedSync] doc=\(documentId) pulled=\(itemJsons.count) applied=\(applied) reconciled=\(reconciled) pushed=\(pushed) purged=\(purged)")
        } catch {
            recordSyncFailure(documentId: documentId, error: error, operation: operation)
        }
    }

    // MARK: - Force sync

    /// Overwrites the cloud copy with this device's document and items.
    /// Destructive to other devices' copies, so the UI confirms first.
    func forcePush(documentId: String) {
        guard !documentId.isEmpty else { return }
        Task { await performForcePush(documentId: documentId) }
    }

    private func performForcePush(documentId: String) async {
        guard !isSyncing else { return }
        isSyncing = true
        defer { isSyncing = false }

        await writePreSyncSnapshot(documentId: documentId)
        guard let prepared = await prepareSync(documentId: documentId, operation: .forcePush) else { return }
        let (userId, db) = prepared
        do {
            let docRef = db.collection(Self.config.USERS_COLLECTION).document(userId)
                .collection(Self.config.DOCUMENTS_COLLECTION).document(documentId)
            let itemsRef = docRef.collection(Self.config.ITEMS_COLLECTION)
            let pushedAt = Self.nowMillis()
            guard let payload = try await bridgeStageForcePush(documentId: documentId, now: pushedAt) else {
                recordFailure(
                    documentId: documentId,
                    message: "This document is not available on this device.",
                    operation: .forcePush
                )
                return
            }
            guard let docMap = Self.documentDict(json: payload.documentJson) else {
                recordFailure(
                    documentId: documentId,
                    message: "Force push failed (invalid local document).",
                    operation: .forcePush
                )
                return
            }
            try await docRef.setData(docMap)
            let itemMaps = payload.itemJsons.compactMap { Self.documentDict(json: $0) }
            let pushed = 1 + (try await pushJsons(itemMaps, into: itemsRef, db: db) { ids, maxUpdated in
                try await bridgeMarkItemsClean(ids: ids, maxUpdatedAt: maxUpdated)
            })

            // Mirror: anything in the cloud collection that is not local is removed.
            let remoteSnapshot = try await itemsRef.getDocuments()
            let extras = NestedForceSync.shared.remoteExtrasToDelete(
                localIds: payload.itemIds,
                remoteIds: remoteSnapshot.documents.map(\.documentID)
            )
            try await deleteDocuments(extras, in: itemsRef, db: db)

            try await bridgeMarkDocumentClean(id: documentId, maxUpdatedAt: pushedAt)
            UserDefaults.standard.set(Double(pushedAt), forKey: Self.lastSyncedAtKey(documentId))
            uiState = NestedSyncUiState(
                status: .synced,
                documentId: documentId,
                lastSyncedAt: Date(timeIntervalSince1970: Double(pushedAt) / 1000.0),
                message: "Force push complete",
                operation: .forcePush
            )
            print("[NestedSync] force push doc=\(documentId) pushed=\(pushed) removedRemote=\(extras.count)")
        } catch {
            recordSyncFailure(documentId: documentId, error: error, operation: .forcePush)
        }
    }

    /// Replaces this device's document and items with the cloud copy.
    /// Aborts without touching local data when the cloud has no live copy.
    func forcePull(documentId: String) {
        guard !documentId.isEmpty else { return }
        Task { await performForcePull(documentId: documentId) }
    }

    private func performForcePull(documentId: String) async {
        guard !isSyncing else { return }
        isSyncing = true
        defer { isSyncing = false }

        await writePreSyncSnapshot(documentId: documentId)
        guard let prepared = await prepareSync(documentId: documentId, operation: .forcePull) else { return }
        let (userId, db) = prepared
        do {
            let docRef = db.collection(Self.config.USERS_COLLECTION).document(userId)
                .collection(Self.config.DOCUMENTS_COLLECTION).document(documentId)
            let itemsRef = docRef.collection(Self.config.ITEMS_COLLECTION)
            let pullStart = Self.nowMillis()

            let docSnapshot = try await docRef.getDocument()
            guard docSnapshot.exists,
                  let data = docSnapshot.data(),
                  (data["deleted"] as? Bool) != true,
                  let docJson = Self.jsonString(for: data, documentId: docSnapshot.documentID)
            else {
                recordFailure(
                    documentId: documentId,
                    message: "No cloud copy to pull.",
                    operation: .forcePull
                )
                return
            }

            let itemSnapshot = try await itemsRef.getDocuments()
            var itemJsons: [String] = []
            for doc in itemSnapshot.documents {
                guard let json = Self.jsonString(for: doc.data(), documentId: doc.documentID) else { continue }
                itemJsons.append(json)
            }
            guard try await bridgeReplaceDocumentFromRemote(documentJson: docJson, itemJsons: itemJsons) else {
                recordFailure(
                    documentId: documentId,
                    message: "Force pull failed (invalid cloud copy).",
                    operation: .forcePull
                )
                return
            }
            UserDefaults.standard.set(Double(pullStart), forKey: Self.lastSyncedAtKey(documentId))
            uiState = NestedSyncUiState(
                status: .synced,
                documentId: documentId,
                lastSyncedAt: Date(timeIntervalSince1970: Double(pullStart) / 1000.0),
                message: "Force pull complete",
                operation: .forcePull
            )
            print("[NestedSync] force pull doc=\(documentId) items=\(itemJsons.count)")
        } catch {
            recordSyncFailure(documentId: documentId, error: error, operation: .forcePull)
        }
    }

    /// Immediate sync of the document list — the drawer entry point.
    /// Extra taps while syncing are ignored.
    func syncDocumentsNow() {
        Task { await syncAllDocuments() }
    }

    /// Manual sync of the document list (all documents, no items): pulls
    /// full remote documents first, pushes remaining dirty document rows
    /// second, and purges uploaded document tombstones last. Open-document sync still owns items.
    func syncAllDocuments() async {
        guard !isSyncing else { return }
        isSyncing = true
        defer { isSyncing = false }

        await writePreSyncSnapshot(documentId: nil)
        guard let prepared = await prepareSync(documentId: nil, operation: .listSync) else { return }
        let (userId, db) = prepared
        do {
            print("[NestedSync] docs started uid=\(userId)")
            let docsRef = db.collection(Self.config.USERS_COLLECTION).document(userId)
                .collection(Self.config.DOCUMENTS_COLLECTION)

            // PULL & MERGE FIRST:
            // Pull full documents. Manual sync converges: LWW applies
            // remote wins, delete detection tombstones clean rows missing remotely.
            var applied = 0
            let pullStart = Self.nowMillis()
            let snapshot = try await docsRef.getDocuments()
            var docJsons: [String] = []
            for doc in snapshot.documents {
                guard let json = Self.jsonString(for: doc.data(), documentId: doc.documentID) else { continue }
                docJsons.append(json)
            }
            for json in docJsons {
                if try await bridgeApplyRemoteDocument(json: json) {
                    applied += 1
                }
            }
            let docIds = docJsons.compactMap { Self.documentDict(json: $0)?["id"] as? String }
            let reconciled = try await bridgeReconcileMissingDocuments(remoteIds: docIds, now: pullStart)

            // PUSH REMAINING DIRTY SECOND:
            // All dirty document rows (batched), plus all dirty items anywhere so list sync never strands edits.
            let docMaps = try await bridgeDirtyDocumentJsons().compactMap { Self.documentDict(json: $0) }
            let pushedDocs = try await pushJsons(
                docMaps,
                into: docsRef,
                db: db
            ) { ids, maxUpdated in
                try await bridgeMarkDocumentsClean(ids: ids, maxUpdatedAt: maxUpdated)
            }
            let pushed = pushedDocs + (try await pushAllDirtyItems(db: db, userId: userId))

            // PURGE TOMBSTONES LAST:
            var purged = 0
            let purgeCutoff = pullStart - QuickNoteRules.shared.PURGE_AFTER_MILLIS
            let purgeableDocs = try await bridgePurgeableDocumentIds(cutoff: purgeCutoff)
            for id in purgeableDocs {
                purged += await purgeItems(
                    itemsRef: docsRef.document(id).collection(Self.config.ITEMS_COLLECTION),
                    documentId: id,
                    cutoff: purgeCutoff
                )
                purged += await purgeDocument(docRef: docsRef.document(id), documentId: id, cutoff: purgeCutoff)
            }

            UserDefaults.standard.set(Double(pullStart), forKey: Self.lastSyncedDocsKey)
            uiState = NestedSyncUiState(
                status: .synced,
                documentId: nil,
                lastSyncedAt: Date(timeIntervalSince1970: Double(pullStart) / 1000.0),
                operation: .listSync
            )
            print("[NestedSync] docs pulled=\(docJsons.count) applied=\(applied) reconciled=\(reconciled) pushed=\(pushed) purged=\(purged)")
        } catch {
            recordSyncFailure(documentId: nil, error: error, operation: .listSync)
        }
    }

    // MARK: - Steps

    /// Force-pulls the cloud tag set into Room. macOS is read-only for tags:
    /// local-only tags are hard-deleted, remote rows replace name/color/sort
    /// order, and device-local usage recency is preserved by the shared
    /// bridge. Invoked by the standalone tag sync button.
    private func pullTags(db: Firestore, userId: String) async throws -> Int {
        let tagsRef = db.collection(Self.config.USERS_COLLECTION).document(userId)
            .collection(Self.config.TAGS_COLLECTION)
        let snapshot = try await tagsRef.getDocuments()
        var jsons: [String] = []
        for doc in snapshot.documents {
            guard let json = Self.jsonString(for: doc.data(), documentId: doc.documentID) else { continue }
            jsons.append(json)
        }
        return try await bridgeReplaceTagsFromRemote(jsons: jsons)
    }

    /// Pre-sync safety snapshot (full nested JSON, last 3 kept). Never
    /// throws: a snapshot must never break a sync.
    private func writePreSyncSnapshot(documentId: String?) async {
        do {
            guard let json = try await bridgeExportSnapshot() else { return }
            let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
                .appendingPathComponent("NestedSyncSnapshots", isDirectory: true)
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            let name = "nested_\(documentId ?? "docs")_\(Self.nowMillis()).json"
            try json.write(to: dir.appendingPathComponent(name), atomically: true, encoding: .utf8)
            let files = try FileManager.default.contentsOfDirectory(
                at: dir,
                includingPropertiesForKeys: [.contentModificationDateKey],
                options: .skipsHiddenFiles
            )
            let dated = try files.map { url -> (URL, Date) in
                let values = try url.resourceValues(forKeys: [.contentModificationDateKey])
                return (url, values.contentModificationDate ?? .distantPast)
            }.sorted { $0.1 < $1.1 }
            for stale in dated.map(\.0).dropLast(Self.snapshotKeep) {
                try? FileManager.default.removeItem(at: stale)
            }
        } catch {
            print("[NestedSync] Pre-sync snapshot failed; continuing sync: \(error)")
        }
    }

    /// Shared online/config/sign-in prologue. Sets uiState and returns nil
    /// when a terminal state was already set (offline or sign-in fail).
    private func prepareSync(
        documentId: String?,
        operation: NestedSyncUiState.Operation = .sync
    ) async -> (String, Firestore)? {
        let last = documentId.map { lastSyncedAt(documentId: $0) } ?? lastSyncedDocsAt()
        online = monitor.currentPath.status == .satisfied
        guard isFirebaseConfigured() else {
            uiState = NestedSyncUiState(
                status: .error, documentId: documentId, lastSyncedAt: last,
                message: "Firebase not configured. Add GoogleService-Info.plist.",
                operation: operation
            )
            return nil
        }
        guard online else {
            uiState = NestedSyncUiState(
                status: .offline, documentId: documentId, lastSyncedAt: last,
                operation: operation
            )
            return nil
        }
        uiState = NestedSyncUiState(
            status: .syncing, documentId: documentId, lastSyncedAt: last,
            operation: operation
        )
        guard let userId = try? await ensureUserId() else {
            recordFailure(
                documentId: documentId,
                message: "Sign-in failed. Try again.",
                operation: operation
            )
            return nil
        }
        // Account switch (link, sign-in/out): clean rows would never upload
        // to the new collection, stranding the device split-brained with a
        // green status. Re-dirty live rows instead.
        let lastUid = UserDefaults.standard.string(forKey: Self.lastUidKey)
        if lastUid != userId {
            do {
                let revived = try await bridgeMarkAllDirty()
                UserDefaults.standard.set(userId, forKey: Self.lastUidKey)
                print("[NestedSync] Account changed; marked \(revived) nested rows dirty for re-upload")
            } catch {
                print("[NestedSync] Account migrate failed; continuing sync: \(error)")
            }
        }
        return (userId, Firestore.firestore(database: Self.config.DATABASE_ID))
    }

    /// Pushes every dirty item across all documents, grouped by parent
    /// collection. Both buttons use this so no edit is ever stranded by
    /// tapping the "wrong" one; pull scopes stay per-button.
    private func pushAllDirtyItems(db: Firestore, userId: String) async throws -> Int {
        let maps = try await bridgeDirtyAllItemJsons().compactMap { Self.documentDict(json: $0) }
        var grouped: [String: [[String: Any]]] = [:]
        for map in maps {
            guard let docId = map["documentId"] as? String, !docId.isEmpty else { continue }
            grouped[docId, default: []].append(map)
        }
        var pushed = 0
        for (docId, group) in grouped {
            let itemsRef = db.collection(Self.config.USERS_COLLECTION).document(userId)
                .collection(Self.config.DOCUMENTS_COLLECTION).document(docId)
                .collection(Self.config.ITEMS_COLLECTION)
            pushed += try await pushJsons(group, into: itemsRef, db: db) { ids, maxUpdated in
                try await bridgeMarkItemsClean(ids: ids, maxUpdatedAt: maxUpdated)
            }
        }
        return pushed
    }

    /// Pushes maps into a collection in batches, clears dirty flags
    /// guarded by the pushed watermark per chunk, and returns the pushed count.
    /// Rows without an id are skipped before batching so counts stay accurate.
    private func pushJsons(
        _ maps: [[String: Any]],
        into collection: CollectionReference,
        db: Firestore,
        markClean: ([String], Int64) async throws -> Void
    ) async throws -> Int {
        let rows = maps.compactMap { map -> (String, Int64, [String: Any])? in
            guard let id = map["id"] as? String else { return nil }
            return (id, (map[Self.updatedAtField] as? NSNumber)?.int64Value ?? 0, map)
        }
        for chunk in rows.chunked(into: Int(Self.config.PUSH_BATCH_SIZE)) {
            let batch = db.batch()
            for (id, _, map) in chunk {
                batch.setData(map, forDocument: collection.document(id))
            }
            try await batch.commit()
            let maxUpdated = chunk.map(\.1).max() ?? 0
            try await markClean(chunk.map(\.0), maxUpdated)
        }
        return rows.count
    }

    /// Deletes remote rows a force push found only in the cloud. Batched like
    /// pushes so a large mirror never exceeds the commit limit.
    private func deleteDocuments(
        _ ids: [String],
        in collection: CollectionReference,
        db: Firestore
    ) async throws {
        guard !ids.isEmpty else { return }
        for chunk in ids.chunked(into: Int(Self.config.PUSH_BATCH_SIZE)) {
            let batch = db.batch()
            for id in chunk {
                batch.deleteDocument(collection.document(id))
            }
            try await batch.commit()
        }
    }

    /// Purges uploaded item tombstones of one document. Returns the count.
    private func purgeItems(itemsRef: CollectionReference, documentId: String, cutoff: Int64) async -> Int {
        var purged = 0
        do {
            let ids = try await bridgePurgeableItemIds(documentId: documentId, cutoff: cutoff)
            for id in ids {
                do {
                    try await itemsRef.document(id).delete()
                    try await bridgeHardDeleteItems(ids: [id])
                    purged += 1
                } catch {
                    print("[NestedSync] Purge failed for item \(id); will retry next sync: \(error)")
                }
            }
        } catch {
            print("[NestedSync] Purge lookup failed for doc \(documentId); will retry next sync: \(error)")
        }
        return purged
    }

    /// Purges one uploaded document tombstone. Skipped while the document
    /// still has dirty items, so list sync can never orphan unsynced item
    /// rows through the cascading hard delete. Returns 0 or 1.
    private func purgeDocument(docRef: DocumentReference, documentId: String, cutoff: Int64) async -> Int {
        do {
            guard try await bridgePurgeableDocumentId(documentId: documentId, cutoff: cutoff) != nil else { return 0 }
            guard try await !bridgeHasDirtyItems(documentId: documentId) else { return 0 }
            try await docRef.delete()
            try await bridgeHardDeleteDocument(id: documentId)
            return 1
        } catch {
            print("[NestedSync] Purge failed for document \(documentId); will retry next sync: \(error)")
            return 0
        }
    }

    private func ensureUserId() async throws -> String? {
        if let uid = Auth.auth().currentUser?.uid { return uid }
        let result = try await Auth.auth().signInAnonymously()
        return result.user.uid
    }

    private func recordFailure(
        documentId: String?,
        message: String,
        operation: NestedSyncUiState.Operation = .sync
    ) {
        let last: Date?
        if let documentId {
            last = lastSyncedAt(documentId: documentId)
        } else {
            last = lastSyncedDocsAt()
        }
        uiState = NestedSyncUiState(
            status: .error,
            documentId: documentId,
            lastSyncedAt: last,
            message: message,
            operation: operation
        )
        print("[NestedSync] \(message)")
    }

    /// Shared catch-block mapping: offline vs failed, surfaced via state.
    private func recordSyncFailure(
        documentId: String?,
        error: Error,
        operation: NestedSyncUiState.Operation = .sync
    ) {
        let message: String
        if !online {
            message = "You're offline. Changes are saved on this device."
        } else {
            message = "Sync failed (\(error.localizedDescription)). Try again."
        }
        recordFailure(documentId: documentId, message: message, operation: operation)
    }

    private func lastSyncedDate(key: String) -> Date? {
        let millis = UserDefaults.standard.double(forKey: key)
        guard millis > 0 else { return nil }
        return Date(timeIntervalSince1970: millis / 1000.0)
    }

    private func lastSyncedAt(documentId: String) -> Date? {
        lastSyncedDate(key: Self.lastSyncedAtKey(documentId))
    }

    private func lastSyncedDocsAt() -> Date? {
        lastSyncedDate(key: Self.lastSyncedDocsKey)
    }

    private func isFirebaseConfigured() -> Bool {
        NSClassFromString("FIRApp") != nil && FirebaseApp.app() != nil
    }

    // MARK: - Document mapping

    private static func documentDict(json: String) -> [String: Any]? {
        guard let data = json.data(using: .utf8),
              let dict = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        else { return nil }
        return dict
    }

    private static func jsonString(for data: [String: Any], documentId: String) -> String? {
        var mutable = data
        mutable["id"] = documentId
        guard JSONSerialization.isValidJSONObject(mutable),
              let jsonData = try? JSONSerialization.data(withJSONObject: mutable)
        else { return nil }
        return String(data: jsonData, encoding: .utf8)
    }

    private static func nowMillis() -> Int64 {
        Int64(Date().timeIntervalSince1970 * 1000)
    }

    // MARK: - Bridge continuations

    private func bridgeDirtyDocumentJson(documentId: String) async throws -> String? {
        try await withCheckedThrowingContinuation { cont in
            bridge().dirtyDocumentJson(documentId: documentId) { json, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: json) }
            }
        }
    }

    private func bridgeDirtyItemJsons(documentId: String) async throws -> [String] {
        try await withCheckedThrowingContinuation { cont in
            bridge().dirtyItemJsons(documentId: documentId) { jsons, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: jsons ?? []) }
            }
        }
    }

    private func bridgeDirtyAllItemJsons() async throws -> [String] {
        try await withCheckedThrowingContinuation { cont in
            bridge().dirtyAllItemJsons { jsons, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: jsons ?? []) }
            }
        }
    }

    private func bridgeDirtyDocumentJsons() async throws -> [String] {
        try await withCheckedThrowingContinuation { cont in
            bridge().dirtyDocumentJsons { jsons, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: jsons ?? []) }
            }
        }
    }

    private func bridgeStageForcePush(documentId: String, now: Int64) async throws -> NestedForcePushPayload? {
        try await withCheckedThrowingContinuation { cont in
            bridge().stageForcePush(documentId: documentId, nowMillis: now) { payload, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: payload) }
            }
        }
    }

    private func bridgeReplaceDocumentFromRemote(documentJson: String, itemJsons: [String]) async throws -> Bool {
        try await withCheckedThrowingContinuation { cont in
            bridge().replaceDocumentFromRemote(documentJson: documentJson, itemJsons: itemJsons) { replaced, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: replaced?.boolValue ?? false) }
            }
        }
    }

    private func bridgeMarkDocumentClean(id: String, maxUpdatedAt: Int64) async throws {
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
            bridge().markDocumentClean(id: id, maxUpdatedAt: maxUpdatedAt) { error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume() }
            }
        }
    }

    private func bridgeMarkItemsClean(ids: [String], maxUpdatedAt: Int64) async throws {
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
            bridge().markItemsClean(ids: ids, maxUpdatedAt: maxUpdatedAt) { error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume() }
            }
        }
    }

    private func bridgeMarkDocumentsClean(ids: [String], maxUpdatedAt: Int64) async throws {
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
            bridge().markDocumentsClean(ids: ids, maxUpdatedAt: maxUpdatedAt) { error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume() }
            }
        }
    }

    private func bridgeApplyRemoteDocument(json: String) async throws -> Bool {
        try await withCheckedThrowingContinuation { cont in
            bridge().applyRemoteDocumentJson(json: json) { applied, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: applied?.boolValue ?? false) }
            }
        }
    }

    private func bridgeHasDirtyItems(documentId: String) async throws -> Bool {
        try await withCheckedThrowingContinuation { cont in
            bridge().hasDirtyItems(documentId: documentId) { dirty, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: dirty?.boolValue ?? false) }
            }
        }
    }

    private func bridgeMarkAllDirty() async throws -> Int {
        try await withCheckedThrowingContinuation { cont in
            bridge().markAllDirty { count, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: Int(truncating: count ?? 0)) }
            }
        }
    }

    private func bridgeExportSnapshot() async throws -> String? {
        try await withCheckedThrowingContinuation { cont in
            bridge().exportNestedSnapshotJson { json, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: json) }
            }
        }
    }

    private func bridgeApplyRemoteItems(jsons: [String]) async throws -> Int {
        try await withCheckedThrowingContinuation { cont in
            bridge().applyRemoteItemJsons(jsons: jsons) { applied, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: Int(truncating: applied ?? 0)) }
            }
        }
    }

    private func bridgeReplaceTagsFromRemote(jsons: [String]) async throws -> Int {
        try await withCheckedThrowingContinuation { cont in
            tagBridge().replaceTagsFromRemote(tagJsons: jsons) { applied, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: Int(truncating: applied ?? 0)) }
            }
        }
    }

    private func bridgePurgeableItemIds(documentId: String, cutoff: Int64) async throws -> [String] {
        try await withCheckedThrowingContinuation { cont in
            bridge().purgeableItemIds(documentId: documentId, cutoffMillis: cutoff) { ids, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: ids ?? []) }
            }
        }
    }

    private func bridgePurgeableDocumentId(documentId: String, cutoff: Int64) async throws -> String? {
        try await withCheckedThrowingContinuation { cont in
            bridge().purgeableDocumentId(documentId: documentId, cutoffMillis: cutoff) { id, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: id) }
            }
        }
    }

    private func bridgePurgeableDocumentIds(cutoff: Int64) async throws -> [String] {
        try await withCheckedThrowingContinuation { cont in
            bridge().purgeableDocumentIds(cutoffMillis: cutoff) { ids, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: ids ?? []) }
            }
        }
    }

    private func bridgeReconcileDocumentMissing(documentId: String, now: Int64) async throws -> Bool {
        try await withCheckedThrowingContinuation { cont in
            bridge().reconcileDocumentMissing(documentId: documentId, nowMillis: now) { reconciled, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: reconciled?.boolValue ?? false) }
            }
        }
    }

    private func bridgeReconcileMissingDocuments(remoteIds: [String], now: Int64) async throws -> Int {
        try await withCheckedThrowingContinuation { cont in
            bridge().reconcileMissingDocuments(remoteIds: remoteIds, nowMillis: now) { reconciled, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: Int(truncating: reconciled ?? 0)) }
            }
        }
    }

    private func bridgeReconcileMissingItems(documentId: String, remoteIds: [String], now: Int64) async throws -> Int {
        try await withCheckedThrowingContinuation { cont in
            bridge().reconcileMissingItems(documentId: documentId, remoteIds: remoteIds, nowMillis: now) { reconciled, error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: Int(truncating: reconciled ?? 0)) }
            }
        }
    }

    private func bridgeHardDeleteItems(ids: [String]) async throws {
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
            bridge().hardDeleteItems(ids: ids) { error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: ()) }
            }
        }
    }

    private func bridgeHardDeleteDocument(id: String) async throws {
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
            bridge().hardDeleteDocument(id: id) { error in
                if let error { cont.resume(throwing: error) }
                else { cont.resume(returning: ()) }
            }
        }
    }
}

private extension Array {
    func chunked(into size: Int) -> [[Element]] {
        guard size > 0 else { return [self] }
        return stride(from: 0, to: count, by: size).map {
            Array(self[$0 ..< Swift.min($0 + size, count)])
        }
    }
}
