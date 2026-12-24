// Firestore and Cloud Functions for the shared Kotlin code: the Swift side of `FirestoreBridge` and
// `FunctionsBridge` (shared/src/commonMain/.../data/firebase/FirebaseBridge.kt). The queries themselves are
// built in Kotlin, the same as the Android app's; this only runs them with the Firebase iOS SDK and converts
// values between Kotlin and Firestore.
import FirebaseAuth
import FirebaseCore
import FirebaseFirestore
import FirebaseFunctions
import Foundation
import Shared

/// Configures Firebase once at launch: from `GoogleService-Info.plist` (production), or, when the build sets
/// `TABSLITE_FIREBASE_USE_PLIST` to NO (CI), from the `TabsLiteFirebase*` Info.plist values the
/// `TABSLITE_FIREBASE_*` build settings fill in: the demo project on the local emulators.
enum FirebaseSetup {
    /// Whether Firebase is configured, so Firestore, Auth and Functions can be used
    static let isConfigured: Bool = configure()

    private static func configure() -> Bool {
        if FirebaseApp.app() != nil { return true }
        let usePlist = (Bundle.main.object(forInfoDictionaryKey: "TabsLiteFirebaseUsePlist") as? String) != "NO"
        if usePlist, Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil {
            FirebaseApp.configure()
            return true
        }
        let info = Bundle.main.infoDictionary ?? [:]
        func value(_ key: String) -> String? {
            guard let text = info[key] as? String, !text.isEmpty, !text.hasPrefix("$(") else { return nil }
            return text
        }
        guard let projectId = value("TabsLiteFirebaseProjectID"), let appId = value("TabsLiteFirebaseAppID") else { return false }
        let options = FirebaseOptions(googleAppID: appId, gcmSenderID: value("TabsLiteFirebaseSenderID") ?? "")
        options.projectID = projectId
        options.apiKey = value("TabsLiteFirebaseAPIKey")
        options.bundleID = Bundle.main.bundleIdentifier ?? "com.gbros.tabslite"
        FirebaseApp.configure(options: options)

        // `TABSLITE_FIREBASE_EMULATOR_HOST` points a build at the local emulators (backend repo README)
        if let host = value("TabsLiteFirebaseEmulatorHost") {
            let settings = Firestore.firestore().settings
            settings.host = "\(host):8080"
            settings.cacheSettings = MemoryCacheSettings()
            settings.isSSLEnabled = false
            Firestore.firestore().settings = settings
            Functions.functions().useEmulator(withHost: host, port: 5001)
            Auth.auth().useEmulator(withHost: host, port: 9099)
        }
        return true
    }
}

/// Converts values between the plain Kotlin values the bridges use and Firestore's
enum FirebaseValues {
    /// A Kotlin value (or a `FirestoreFieldValue`) as Firestore takes it
    static func toFirestore(_ value: Any) -> Any {
        switch value {
        case is Shared.FirestoreFieldValue.ServerTimestamp: return FieldValue.serverTimestamp()
        case is Shared.FirestoreFieldValue.Delete: return FieldValue.delete()
        case let union as Shared.FirestoreFieldValue.ArrayUnion: return FieldValue.arrayUnion(union.values.map { toFirestore($0) })
        case let remove as Shared.FirestoreFieldValue.ArrayRemove: return FieldValue.arrayRemove(remove.values.map { toFirestore($0) })
        case let time as Shared.FirestoreFieldValue.Timestamp:
            return Timestamp(date: Date(timeIntervalSince1970: Double(time.epochMillis) / 1000))
        case let bool as KotlinBoolean: return bool.boolValue
        case let double as KotlinDouble: return double.doubleValue
        case let float as KotlinFloat: return Double(float.floatValue)
        case let number as NSNumber: return number.int64Value
        case let text as String: return text
        case let list as [Any]: return list.map { toFirestore($0) }
        case let map as [String: Any]: return toFirestoreMap(map)
        default: return value
        }
    }

    static func toFirestoreMap(_ fields: [String: Any]) -> [String: Any] { fields.mapValues { toFirestore($0) } }

    /// A Firestore value as a plain Kotlin value: Longs, Doubles and Booleans boxed for Kotlin, timestamps as
    /// epoch milliseconds, nulls left out of maps but kept in lists
    static func plain(_ value: Any) -> Any? {
        switch value {
        case is NSNull: return nil
        case let text as String: return text
        case let timestamp as Timestamp:
            return KotlinLong(longLong: timestamp.seconds * 1000 + Int64(timestamp.nanoseconds / 1_000_000))
        case let number as NSNumber:
            if CFGetTypeID(number) == CFBooleanGetTypeID() { return KotlinBoolean(bool: number.boolValue) }
            if CFNumberIsFloatType(number) { return KotlinDouble(double: number.doubleValue) }
            return KotlinLong(longLong: number.int64Value)
        // nulls stay in lists (as NSNull, which Kotlin reads as null), so the items keep their indices
        case let list as [Any]: return list.map { plain($0) ?? NSNull() }
        case let map as [String: Any]: return plainMap(map)
        case let reference as DocumentReference: return reference.path
        default: return value
        }
    }

    static func plainMap(_ map: [String: Any]) -> [String: Any] { map.compactMapValues { plain($0) } }

    /// An error from Firestore or Functions, with its code named as the Android SDKs name it. Functions passes on
    /// URLSession's error when it can't reach the server, which is `UNAVAILABLE` (offline) to the shared code.
    static func bridgeError(_ error: Error) -> Shared.FirebaseBridgeError {
        let nsError = error as NSError
        let known = nsError.domain == FirestoreErrorDomain || nsError.domain == FunctionsErrorDomain
        let code = if nsError.domain == NSURLErrorDomain {
            "UNAVAILABLE"
        } else {
            known && codeNames.indices.contains(nsError.code) ? codeNames[nsError.code] : "UNKNOWN"
        }
        return Shared.FirebaseBridgeError(code: code, message: nsError.localizedDescription)
    }

    /// gRPC status codes, which Firestore and Functions both use, by number
    private static let codeNames = [
        "OK", "CANCELLED", "UNKNOWN", "INVALID_ARGUMENT", "DEADLINE_EXCEEDED", "NOT_FOUND", "ALREADY_EXISTS",
        "PERMISSION_DENIED", "RESOURCE_EXHAUSTED", "FAILED_PRECONDITION", "ABORTED", "OUT_OF_RANGE", "UNIMPLEMENTED",
        "INTERNAL", "UNAVAILABLE", "DATA_LOSS", "UNAUTHENTICATED",
    ]

    /// What the bridges report when Firebase isn't configured in this build
    static let notConfigured = Shared.FirebaseBridgeError(code: "UNAVAILABLE", message: "Firebase isn't configured in this build")
}

/// `FirestoreBridge` over the Firebase iOS SDK
final class FirebaseFirestoreBridge: NSObject, Shared.FirestoreBridge {
    private var db: Firestore? { FirebaseSetup.isConfigured ? Firestore.firestore() : nil }

    func autoId(collectionPath: String) -> String {
        db?.collection(collectionPath).document().documentID ?? UUID().uuidString
    }

    func getDocument(path: String, serverOnly: Bool, callback: any Shared.FirestoreDocumentCallback) {
        guard let db else { return callback.onError(error: FirebaseValues.notConfigured) }
        db.document(path).getDocument(source: serverOnly ? .server : .default) { snapshot, error in
            if let error { return callback.onError(error: FirebaseValues.bridgeError(error)) }
            callback.onDocument(document: snapshot.flatMap { Self.document($0) })
        }
    }

    func getQuery(query: Shared.FirestoreQuery, serverOnly: Bool, callback: any Shared.FirestoreQueryCallback) {
        guard let db else { return callback.onError(error: FirebaseValues.notConfigured) }
        Self.query(query, in: db).getDocuments(source: serverOnly ? .server : .default) { snapshot, error in
            if let error { return callback.onError(error: FirebaseValues.bridgeError(error)) }
            guard let snapshot else { return callback.onError(error: FirebaseValues.notConfigured) }
            callback.onSnapshot(snapshot: Self.snapshot(snapshot))
        }
    }

    func setDocument(path: String, fields: [String: Any], merge: Bool, callback: any Shared.FirestoreWriteCallback) {
        guard let db else { return callback.onError(error: FirebaseValues.notConfigured) }
        db.document(path).setData(FirebaseValues.toFirestoreMap(fields), merge: merge) { error in
            Self.finish(error, callback)
        }
    }

    func updateDocument(path: String, fields: [String: Any], callback: any Shared.FirestoreWriteCallback) {
        guard let db else { return callback.onError(error: FirebaseValues.notConfigured) }
        db.document(path).updateData(FirebaseValues.toFirestoreMap(fields)) { error in
            Self.finish(error, callback)
        }
    }

    func deleteDocument(path: String, callback: any Shared.FirestoreWriteCallback) {
        guard let db else { return callback.onError(error: FirebaseValues.notConfigured) }
        db.document(path).delete { error in
            Self.finish(error, callback)
        }
    }

    func commitBatch(writes: [Shared.FirestoreWrite], callback: any Shared.FirestoreWriteCallback) {
        guard let db else { return callback.onError(error: FirebaseValues.notConfigured) }
        let batch = db.batch()
        for write in writes {
            switch onEnum(of: write) {
            case .set(let set):
                batch.setData(FirebaseValues.toFirestoreMap(set.fields), forDocument: db.document(set.path), merge: set.merge)
            case .update(let update):
                batch.updateData(FirebaseValues.toFirestoreMap(update.fields), forDocument: db.document(update.path))
            case .delete(let delete):
                batch.deleteDocument(db.document(delete.path))
            }
        }
        batch.commit { error in
            Self.finish(error, callback)
        }
    }

    func listenDocument(path: String, callback: any Shared.FirestoreDocumentCallback) -> any Shared.FirestoreListener {
        guard let db else {
            callback.onError(error: FirebaseValues.notConfigured)
            return Registration(nil)
        }
        return Registration(db.document(path).addSnapshotListener { snapshot, error in
            if let error { return callback.onError(error: FirebaseValues.bridgeError(error)) }
            callback.onDocument(document: snapshot.flatMap { Self.document($0) })
        })
    }

    func listenQuery(query: Shared.FirestoreQuery, includeMetadataChanges: Bool, callback: any Shared.FirestoreQueryCallback) -> any Shared.FirestoreListener {
        guard let db else {
            callback.onError(error: FirebaseValues.notConfigured)
            return Registration(nil)
        }
        return Registration(Self.query(query, in: db).addSnapshotListener(includeMetadataChanges: includeMetadataChanges) { snapshot, error in
            if let error { return callback.onError(error: FirebaseValues.bridgeError(error)) }
            guard let snapshot else { return }
            callback.onSnapshot(snapshot: Self.snapshot(snapshot))
        })
    }

    func runTransaction(path: String, update: any Shared.FirestoreTransactionUpdate, callback: any Shared.FirestoreTransactionCallback) {
        guard let db else { return callback.onError(error: FirebaseValues.notConfigured) }
        let reference = db.document(path)
        db.runTransaction({ transaction, errorPointer -> Any? in
            let snapshot: DocumentSnapshot
            do {
                snapshot = try transaction.getDocument(reference)
            } catch {
                errorPointer?.pointee = error as NSError
                return nil
            }
            let write = update.update(current: Self.document(snapshot))
            if let merge = write.merge {
                transaction.setData(FirebaseValues.toFirestoreMap(merge), forDocument: reference, merge: true)
            }
            return write.result
        }, completion: { result, error in
            if let error { return callback.onError(error: FirebaseValues.bridgeError(error)) }
            callback.onResult(result: result as? String ?? "")
        })
    }

    // MARK: conversions

    private static func query(_ query: Shared.FirestoreQuery, in db: Firestore) -> Query {
        var result: Query = query.isCollectionGroup ? db.collectionGroup(query.collectionPath) : db.collection(query.collectionPath)
        if let filter = query.filter { result = result.whereFilter(firestoreFilter(filter)) }
        if query.limit > 0 { result = result.limit(to: Int(query.limit)) }
        return result
    }

    private static func firestoreFilter(_ filter: Shared.FirestoreFilter) -> Filter {
        switch onEnum(of: filter) {
        case .equalTo(let equal):
            return Filter.whereField(equal.field, isEqualTo: FirebaseValues.toFirestore(equal.value))
        case .inArray(let among):
            return Filter.whereField(among.field, in: among.values.map { FirebaseValues.toFirestore($0) })
        case .arrayContains(let contains):
            return Filter.whereField(contains.field, arrayContains: FirebaseValues.toFirestore(contains.value))
        case .greaterThan(let greater):
            return Filter.whereField(greater.field, isGreaterThan: FirebaseValues.toFirestore(greater.value))
        case .and(let all):
            return Filter.andFilter(all.filters.map { firestoreFilter($0) })
        case .or(let either):
            return Filter.orFilter(either.filters.map { firestoreFilter($0) })
        }
    }

    private static func document(_ snapshot: DocumentSnapshot) -> Shared.FirestoreDocument? {
        guard snapshot.exists, let data = snapshot.data() else { return nil }
        return Shared.FirestoreDocument(id: snapshot.documentID, fields: FirebaseValues.plainMap(data))
    }

    private static func snapshot(_ snapshot: QuerySnapshot) -> Shared.FirestoreQuerySnapshot {
        Shared.FirestoreQuerySnapshot(
            documents: snapshot.documents.compactMap { document($0) },
            isFromCache: snapshot.metadata.isFromCache
        )
    }

    private static func finish(_ error: Error?, _ callback: any Shared.FirestoreWriteCallback) {
        if let error {
            callback.onError(error: FirebaseValues.bridgeError(error))
        } else {
            callback.onDone()
        }
    }

    private final class Registration: NSObject, Shared.FirestoreListener {
        private let registration: ListenerRegistration?
        init(_ registration: ListenerRegistration?) { self.registration = registration }
        func remove() { registration?.remove() }
    }
}

/// `FunctionsBridge` over the Firebase iOS SDK's callable functions
final class FirebaseFunctionsBridge: NSObject, Shared.FunctionsBridge {
    func call(name: String, data: [String: Any]?, callback: any Shared.FunctionsCallback) {
        guard FirebaseSetup.isConfigured else { return callback.onError(error: FirebaseValues.notConfigured) }
        Functions.functions().httpsCallable(name).call(data.map { FirebaseValues.toFirestoreMap($0) }) { result, error in
            if let error { return callback.onError(error: FirebaseValues.bridgeError(error)) }
            callback.onResult(data: result.flatMap { FirebaseValues.plain($0.data) })
        }
    }
}
