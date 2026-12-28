import SharedStubs
import SwiftUI

extension EnvironmentValues {
    /// Makes the ViewModel of `ManageTagsSheet`, which opens over whichever screen shows the tags; nil outside the app's windows
    @Entry var makeManageTags: (() -> any ManageTagsViewModeling)? = nil
}

/// The names of the user's tags on a song, on one quiet line
struct TagNames: View {
    let names: [String]

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            Image(systemName: "tag").imageScale(.small)
            Text(names.joined(separator: " · ")).multilineTextAlignment(.leading)
        }
        .foregroundStyle(.secondary)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(L.s("song_tags_description", names.joined(separator: ", ")))
    }
}

/// The user's tags with a check mark at each that the song has (or a dash, if only some of the picked songs have it), to tick and
/// untick, under a field that finds a tag or names a new one (`TagsDialog.kt`)
struct TagsSheet: View {
    let checklist: TagChecklistUiState
    /// Done was tapped, with what changed; not called if nothing did
    let onChange: (TagChange) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @State private var ticks = ChecklistTicks()
    /// The names of new tags, which are only made with Done
    @State private var created: [String] = []
    @State private var managing = false

    var body: some View {
        NavigationStack {
            List {
                TextField(L.s("tags_find_or_create"), text: $text)
                    .submitLabel(.done)
                    .onSubmit(submit)
                    .onChange(of: text) { _, typed in
                        if typed.utf16.count > SongTag.maxNameLength { text = SongTag.cleanName(typed) }
                    }
                if let newName {
                    Button { create(newName) } label: { Label(L.s("action_create_tag", newName), systemImage: "plus") }
                }
                ForEach(created, id: \.self) { name in
                    ChecklistRow(title: name, isTicked: true) { created.removeAll { $0 == name } }
                }
                ForEach(checklist.find(text)) { tag in
                    ChecklistRow(title: tag.name, isTicked: ticks.isTicked(tag.tagId, withAll: checklist.withAll, withSome: checklist.withSome)) {
                        ticks.toggle(tag.tagId, withAll: checklist.withAll, withSome: checklist.withSome)
                        text = ""
                    }
                }
                if checklist.tags.isEmpty {
                    if created.isEmpty && newName == nil { Text(L.s("tags_about")).foregroundStyle(.secondary) }
                } else {
                    Button(L.s("action_manage_tags")) { managing = true }
                }
            }
            .navigationTitle(L.s("title_tags"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("generic_action_cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("generic_action_done"), action: done)
                }
            }
            .manageTagsSheet(isPresented: $managing)
        }
        .presentationDetents([.medium, .large])
    }

    /// The name of the tag the field would make, or nil if it wouldn't
    private var newName: String? { checklist.newName(text, added: created) }
    /// The tag whose whole name was typed, which means it as much as a tap on it
    private var named: SongTag? { checklist.tags.first { SongTag.key($0.name) == SongTag.key(text) } }

    private func create(_ name: String) {
        created.append(name)
        text = ""
    }

    private func submit() {
        if let newName {
            create(newName)
        } else if let named {
            ticks.tick(named.tagId, withAll: checklist.withAll)
            text = ""
        }
    }

    private func done() {
        var ticks = ticks
        var created = created
        // a name still in the field was typed to be added
        if let newName { created.append(newName) } else if let named { ticks.tick(named.tagId, withAll: checklist.withAll) }
        let tagIds = Set(checklist.tags.map(\.tagId))
        let change = TagChange(add: ticks.ticked.intersection(tagIds), remove: ticks.unticked.intersection(tagIds), create: created)
        if !change.isEmpty { onChange(change) }
        dismiss()
    }
}

/// The user's tags with how many songs each has, to rename and delete (`ManageTagsDialog.kt`)
struct ManageTagsSheet: View {
    let viewModel: any ManageTagsViewModeling
    @Environment(\.dismiss) private var dismiss
    @State private var renaming: SongTag?
    @State private var deleting: SongTag?

    private var state: ManageTagsUiState { viewModel.state }

    var body: some View {
        NavigationStack {
            List {
                if state.tags.isEmpty && !state.isLoading { Text(L.s("tags_about")).foregroundStyle(.secondary) }
                ForEach(state.tags) { item in
                    HStack(spacing: 20) {
                        VStack(alignment: .leading) {
                            Text(item.tag.name)
                            Text(L.plural("tag_song_count", item.songCount)).font(.caption).foregroundStyle(.secondary)
                        }
                        .accessibilityElement(children: .combine)
                        Spacer()
                        Button { renaming = item.tag } label: { Image(systemName: "pencil") }
                            .accessibilityLabel(L.s("action_rename_tag", item.tag.name))
                        Button(role: .destructive) { deleting = item.tag } label: { Image(systemName: "trash") }
                            .accessibilityLabel(L.s("action_delete_tag", item.tag.name))
                    }
                    // each button is its own: in a list, a plain row would send a tap to all of them
                    .buttonStyle(.borderless)
                }
            }
            .navigationTitle(L.s("action_manage_tags"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(L.s("generic_action_done")) { dismiss() } }
            }
            .sheet(item: $renaming) { tag in
                RenameTagSheet(tag: tag, mergeTarget: { state.mergeTarget(tagId: tag.tagId, name: $0) }) {
                    viewModel.rename(tagId: tag.tagId, name: $0)
                }
            }
            .alert(
                L.s("tag_delete_confirm_title", deleting?.name ?? ""),
                isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }),
                presenting: deleting
            ) { tag in
                Button(L.s("generic_action_delete"), role: .destructive) { viewModel.delete(tagId: tag.tagId) }
                Button(L.s("generic_action_cancel"), role: .cancel) {}
            } message: { _ in
                Text(L.s("tag_delete_confirm_message"))
            }
        }
    }
}

/// Asks for a tag's new name, and says so if there's already a tag of that name, which it then merges into
private struct RenameTagSheet: View {
    let tag: SongTag
    /// The tag that already has the name
    let mergeTarget: (String) -> SongTag?
    let onRename: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @FocusState private var focused: Bool

    init(tag: SongTag, mergeTarget: @escaping (String) -> SongTag?, onRename: @escaping (String) -> Void) {
        self.tag = tag
        self.mergeTarget = mergeTarget
        self.onRename = onRename
        _name = State(initialValue: tag.name)
    }

    var body: some View {
        let target = mergeTarget(name)
        let clean = SongTag.cleanName(name)
        let canRename = !clean.isEmpty && clean != tag.name
        NavigationStack {
            Form {
                Section {
                    TextField(L.s("title_rename_tag"), text: $name)
                        .focused($focused)
                        .submitLabel(.done)
                        // merging can't be undone, so it takes the button that says so
                        .onSubmit { if canRename && target == nil { rename() } }
                        .onChange(of: name) { _, typed in
                            if typed.utf16.count > SongTag.maxNameLength { name = SongTag.cleanName(typed) }
                        }
                } footer: {
                    if let target { Text(L.s("tag_merge_message", target.name)) }
                }
            }
            .navigationTitle(L.s("title_rename_tag"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("generic_action_cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s(target == nil ? "action_rename" : "action_merge"), action: rename).disabled(!canRename)
                }
            }
            .onAppear { focused = true }
        }
        .presentationDetents([.medium])
    }

    private func rename() {
        onRename(name)
        dismiss()
    }
}

/// The last item of a menu of tags, which opens the list to rename and delete them
struct ManageTagsButton: View {
    let action: () -> Void

    var body: some View {
        Divider()
        // the menu stays open to pick several tags, but would cover the list
        Button(L.s("action_manage_tags"), systemImage: "pencil", action: action).menuActionDismissBehavior(.enabled)
    }
}

private struct ManageTagsModifier: ViewModifier {
    @Binding var isPresented: Bool
    @Environment(\.makeManageTags) private var makeManageTags

    func body(content: Content) -> some View {
        content.sheet(isPresented: $isPresented) {
            if let makeManageTags { WithViewModel(make: makeManageTags) { ManageTagsSheet(viewModel: $0) } }
        }
    }
}

extension View {
    /// Opens the list to rename and delete tags in while `isPresented`
    func manageTagsSheet(isPresented: Binding<Bool>) -> some View { modifier(ManageTagsModifier(isPresented: isPresented)) }
}
