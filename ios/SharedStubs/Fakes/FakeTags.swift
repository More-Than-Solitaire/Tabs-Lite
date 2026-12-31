import Foundation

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

    /// Makes `change` to the tags of the tabs `tabIds`, and returns what to say
    func changeTags(tabIds: Set<String>, change: TagChange) -> UserMessage {
        for tagId in change.add { taggedTabs[tagId, default: []].formUnion(tabIds) }
        for tagId in change.remove { taggedTabs[tagId]?.subtract(tabIds) }
        for new in change.create {
            let tag = SongTag(tagId: (tags.map(\.tagId).max() ?? 0) + 1, name: new.name, color: new.color)
            tags.append(tag)
            taggedTabs[tag.tagId] = tabIds
        }
        tags.sort { SongTag.key($0.name) < SongTag.key($1.name) }
        return UserMessage(.messageTagsChanged)
    }
}
