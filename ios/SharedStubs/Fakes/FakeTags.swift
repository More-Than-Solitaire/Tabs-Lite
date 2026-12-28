import Foundation
import Observation

extension FakeStore {
    /// The checklist of the tags for the songs with `tabIds`, as `TagChecklistUiState.of` makes it
    func tagChecklist(tabIds: Set<String>) -> TagChecklistUiState {
        var checklist = TagChecklistUiState(tags: tags)
        for tag in tags {
            let count = tabIds.intersection(taggedTabs[tag.tagId] ?? []).count
            if count == 0 { continue }
            if count == tabIds.count { checklist.withAll.insert(tag.tagId) } else { checklist.withSome.insert(tag.tagId) }
        }
        return checklist
    }

    /// The names of each tagged tab's tags, by tab ID
    var tagNames: [String: [String]] {
        var names: [String: [String]] = [:]
        for tag in tags { for tabId in taggedTabs[tag.tagId] ?? [] { names[tabId, default: []].append(tag.name) } }
        return names
    }

    /// Makes `change` to the tags of the tabs `tabIds`, and returns what to say
    func changeTags(tabIds: Set<String>, change: TagChange) -> UserMessage {
        for tagId in change.add { taggedTabs[tagId, default: []].formUnion(tabIds) }
        for tagId in change.remove { taggedTabs[tagId]?.subtract(tabIds) }
        for name in change.create {
            let tag = SongTag(tagId: (tags.map(\.tagId).max() ?? 0) + 1, name: name)
            tags.append(tag)
            taggedTabs[tag.tagId] = tabIds
        }
        tags.sort { SongTag.key($0.name) < SongTag.key($1.name) }
        return UserMessage(.messageTagsChanged)
    }

    /// The tabs with every one of the tags `tagIds` that have the words of `query`
    func tagged(_ tagIds: Set<Int>, query: String) -> [Tab] {
        let words = query.lowercased().split(separator: " ")
        return tabs.values
            .filter { tab in tagIds.allSatisfy { taggedTabs[$0]?.contains(tab.tabId) == true } }
            .filter { tab in words.allSatisfy { (tab.songName + " " + tab.artistName).lowercased().contains($0) } }
            .sorted { $0.songName < $1.songName }
    }
}

@Observable
public final class FakeManageTagsViewModel: ManageTagsViewModeling {
    private let store: FakeStore
    public init(store: FakeStore = .shared) { self.store = store }

    public var state: ManageTagsUiState {
        ManageTagsUiState(tags: store.tags.map { .init(tag: $0, songCount: store.taggedTabs[$0.tagId]?.count ?? 0) })
    }

    public func rename(tagId: Int, name: String) {
        if let target = state.mergeTarget(tagId: tagId, name: name) {
            store.taggedTabs[target.tagId, default: []].formUnion(store.taggedTabs[tagId] ?? [])
            delete(tagId: tagId)
        } else if let index = store.tags.firstIndex(where: { $0.tagId == tagId }) {
            store.tags[index].name = SongTag.cleanName(name)
            store.tags.sort { SongTag.key($0.name) < SongTag.key($1.name) }
        }
    }

    public func delete(tagId: Int) {
        store.tags.removeAll { $0.tagId == tagId }
        store.taggedTabs[tagId] = nil
    }
}
