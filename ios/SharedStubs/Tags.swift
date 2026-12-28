import Foundation

/// `data.tag.SongTag`: one of the user's own labels for songs, like "Campfire" (not a guitar tab)
public struct SongTag: Identifiable, Hashable, Sendable {
    /// The longest name, in UTF-16 units
    public static let maxNameLength = 30

    public var tagId: Int
    public var name: String
    /// Any #RRGGBB in capitals, not only a `TagColor`; `TagChipColors` has what to draw with it
    public var color: String
    public var id: Int { tagId }
    public init(tagId: Int, name: String, color: String = TagColor.defaultHex) {
        self.tagId = tagId
        self.name = name
        self.color = color
    }

    /// `name` as it's stored: on one line, without spaces around it and at most `maxNameLength` long; empty if there's nothing left
    public static func cleanName(_ name: String) -> String {
        let line = name.split(whereSeparator: \.isWhitespace).joined(separator: " ")
        if line.utf16.count <= maxNameLength { return line }
        var cut = ""
        for character in line {
            if cut.utf16.count + character.utf16.count > maxNameLength { break }
            cut.append(character)
        }
        return cut.trimmingCharacters(in: .whitespaces)
    }

    /// What makes two names the same tag: case, Latin accents and apostrophes don't matter
    public static func key(_ name: String) -> String {
        let clean = cleanName(name)
        let folded = clean.decomposedStringWithCanonicalMapping
            .replacingOccurrences(of: "([A-Za-z])[\\u0300-\\u036f]+", with: "$1", options: .regularExpression)
            .precomposedStringWithCanonicalMapping
            .filter { !"'\u{2018}\u{2019}".contains($0) }
            .lowercased()
        return folded.isEmpty ? clean : folded
    }
}

/// `ui.common.TagChecklistUiState`: the user's tags with which of them a song has, or several picked together
public struct TagChecklistUiState: Hashable, Sendable {
    /// Every tag, by name
    public var tags: [SongTag] = []
    /// The IDs of the tags that every one of the songs has
    public var withAll: Set<Int> = []
    /// The IDs of the tags that some of the songs have, but not all
    public var withSome: Set<Int> = []
    public init(tags: [SongTag] = [], withAll: Set<Int> = [], withSome: Set<Int> = []) {
        self.tags = tags
        self.withAll = withAll
        self.withSome = withSome
    }

    /// The tags every one of the songs has
    public var onAll: [SongTag] { tags.filter { withAll.contains($0.tagId) } }

    /// The tags whose names have `text` in them, whatever its case and accents; all of them for no text
    public func find(_ text: String) -> [SongTag] {
        let key = SongTag.key(text)
        return key.isEmpty ? tags : tags.filter { SongTag.key($0.name).contains(key) }
    }

    /// The color to offer for another new tag, beside the ones there are and the new ones `added`
    public func suggestedColor(added: [NewTag] = []) -> String { TagColor.suggest(used: tags.map(\.color) + added.map(\.color)) }

    /// The name of the tag that could be made from `text`, or nil if it's empty, there is one, or it's among the new ones `added`
    public func newName(_ text: String, added: [NewTag] = []) -> String? {
        let name = SongTag.cleanName(text)
        let key = SongTag.key(name)
        return name.isEmpty || (tags.map(\.name) + added.map(\.name)).contains { SongTag.key($0) == key } ? nil : name
    }
}

/// `data.tag.TagRepository.NewTag`: a tag to make
public struct NewTag: Identifiable, Hashable, Sendable {
    public var name: String
    /// As in `SongTag`
    public var color: String
    public var id: String { name }
    public init(name: String, color: String) {
        self.name = name
        self.color = color
    }
}

/// `data.tag.TagRepository.Change`: what the user changed in the tags of some songs
public struct TagChange: Hashable, Sendable {
    /// The IDs of the tags to add to every song
    public var add: Set<Int>
    /// The IDs of the tags to remove from every song
    public var remove: Set<Int>
    /// New tags to add to every song
    public var create: [NewTag]
    /// Whether nothing changed
    public var isEmpty: Bool { add.isEmpty && remove.isEmpty && create.isEmpty }
    public init(add: Set<Int> = [], remove: Set<Int> = [], create: [NewTag] = []) {
        self.add = add
        self.remove = remove
        self.create = create
    }
}

/// `ui.search.SearchTagsUiState`: the user's tags in the search bar, to search only the songs with every one picked
public struct SearchTagsUiState: Hashable, Sendable {
    /// A tag, how many songs it would leave, and whether it's picked
    public struct Item: Identifiable, Hashable, Sendable {
        public var tag: SongTag
        public var songCount: Int
        public var picked: Bool
        public var id: Int { tag.tagId }
        public init(tag: SongTag, songCount: Int, picked: Bool) {
            self.tag = tag
            self.songCount = songCount
            self.picked = picked
        }
    }

    public var tags: [Item]
    /// The IDs of the picked tags; while there are any, a search only looks at the songs with them
    public var picked: Set<Int> { Set(tags.filter(\.picked).map(\.id)) }
    public init(tags: [Item] = []) { self.tags = tags }
}

/// `ui.tags.ManageTagsUiState`: what the screen to change and delete tags shows
public struct ManageTagsUiState: Hashable, Sendable {
    /// A tag, and how many songs have it
    public struct Item: Identifiable, Hashable, Sendable {
        public var tag: SongTag
        public var songCount: Int
        public var id: Int { tag.tagId }
        public init(tag: SongTag, songCount: Int) {
            self.tag = tag
            self.songCount = songCount
        }
    }

    /// The user's tags, by name
    public var tags: [Item]
    /// Whether the tags haven't been read yet
    public var isLoading: Bool
    public init(tags: [Item] = [], isLoading: Bool = false) {
        self.tags = tags
        self.isLoading = isLoading
    }

    /// The other tag that renaming `tagId` to `name` would merge it into, or nil if there's none of that name
    public func mergeTarget(tagId: Int, name: String) -> SongTag? {
        let key = SongTag.key(name)
        return tags.first { $0.id != tagId && SongTag.key($0.tag.name) == key }?.tag
    }
}
