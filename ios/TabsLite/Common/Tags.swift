import SharedStubs
import SwiftUI

extension EnvironmentValues {
    /// Makes the ViewModel of `ManageTagsSheet`, which opens over whichever screen shows the tags; nil outside the app's windows
    @Entry var makeManageTags: (() -> any ManageTagsViewModeling)? = nil
}

/// The user's tags as chips to pick, checked if the song has the tag (or with a dash, if only some of the picked songs have it), under
/// a field that finds a tag or names a new one, which its plus button makes (`TagsDialog.kt`)
struct TagsSheet: View {
    let checklist: TagChecklistUiState
    /// Done was tapped, with what changed; not called if nothing did
    let onChange: (TagChange) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @State private var ticks = ChecklistTicks()
    /// New tags, which are only made with Done
    @State private var created: [NewTag] = []
    /// The new tag that's being given a color
    @State private var naming: NewTag?
    @State private var managing = false

    var body: some View {
        NavigationStack {
            List {
                HStack {
                    TextField(L.s("tags_find_or_create"), text: $text)
                        .submitLabel(.done)
                        .onSubmit(submit)
                        .onChange(of: text) { _, typed in
                            if typed.utf16.count > SongTag.maxNameLength { text = SongTag.cleanName(typed) }
                        }
                    Button(action: startNaming) { Image(systemName: "plus.circle.fill").imageScale(.large) }
                        .buttonStyle(.borderless)
                        .disabled(newName == nil)
                        .accessibilityLabel(L.s("title_new_tag"))
                }
                chips
                if !checklist.tags.isEmpty { Button(L.s("action_manage_tags")) { managing = true } }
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
            .sheet(item: $naming) { tag in
                NewTagSheet(tag: tag) { color in
                    created.append(NewTag(name: tag.name, color: color))
                    text = ""
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    /// The new tags and the ones with the typed text in their names, or what to do if there are none
    @ViewBuilder private var chips: some View {
        let found = checklist.find(text)
        if !created.isEmpty || !found.isEmpty {
            FlowLayout(spacing: 8, lineSpacing: 8) {
                ForEach(created) { tag in
                    PickableTagChip(name: tag.name, color: tag.color, isPicked: true) { created.removeAll { $0 == tag } }
                }
                ForEach(found) { tag in
                    PickableTagChip(name: tag.name, color: tag.color, isPicked: ticks.isTicked(tag.tagId, withAll: checklist.withAll, withSome: checklist.withSome)) {
                        ticks.toggle(tag.tagId, withAll: checklist.withAll, withSome: checklist.withSome)
                        text = ""
                    }
                }
            }
        }
        if let newName, found.isEmpty {
            Text(L.s("tags_create_hint", newName)).foregroundStyle(.secondary)
        } else if checklist.tags.isEmpty && created.isEmpty {
            Text(L.s("tags_about")).foregroundStyle(.secondary)
        }
    }

    /// The name of the tag the field would make, or nil if it wouldn't
    private var newName: String? { checklist.newName(text, added: created) }
    /// The tag whose whole name was typed, which means it as much as a tap on it
    private var named: SongTag? { checklist.tags.first { SongTag.key($0.name) == SongTag.key(text) } }

    /// Asks for the color of the tag the field names, if it names a new one
    private func startNaming() {
        if let newName { naming = NewTag(name: newName, color: checklist.suggestedColor(added: created)) }
    }

    private func submit() {
        if newName != nil {
            startNaming()
        } else if let named {
            ticks.tick(named.tagId, withAll: checklist.withAll)
            text = ""
        }
    }

    private func done() {
        var ticks = ticks
        var created = created
        // a name still in the field was typed to be added
        if let newName { created.append(NewTag(name: newName, color: checklist.suggestedColor(added: created))) } else if let named { ticks.tick(named.tagId, withAll: checklist.withAll) }
        let tagIds = Set(checklist.tags.map(\.tagId))
        let change = TagChange(add: ticks.ticked.intersection(tagIds), remove: ticks.unticked.intersection(tagIds), create: created)
        if !change.isEmpty { onChange(change) }
        dismiss()
    }
}

/// Asks for the color of a new tag, starting with the one it has
private struct NewTagSheet: View {
    let tag: NewTag
    /// Create was tapped, with the chosen color
    let onCreate: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var color: String

    init(tag: NewTag, onCreate: @escaping (String) -> Void) {
        self.tag = tag
        self.onCreate = onCreate
        _color = State(initialValue: tag.color)
    }

    var body: some View {
        NavigationStack {
            Form {
                TagLabel(name: tag.name, color: color)
                TagColorPicker(color: $color)
            }
            .navigationTitle(L.s("title_new_tag"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("generic_action_cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("action_create_tag")) {
                        onCreate(color)
                        dismiss()
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

/// The user's tags with how many songs each has, to change with a tap and delete with a swipe (`ManageTagsDialog.kt`)
struct ManageTagsSheet: View {
    let viewModel: any ManageTagsViewModeling
    @Environment(\.dismiss) private var dismiss
    @State private var editing: SongTag?
    @State private var deleting: SongTag?

    private var state: ManageTagsUiState { viewModel.state }

    var body: some View {
        NavigationStack {
            List {
                if state.tags.isEmpty && !state.isLoading { Text(L.s("tags_about")).foregroundStyle(.secondary) }
                ForEach(state.tags) { item in
                    Button { editing = item.tag } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                TagLabel(name: item.tag.name, color: item.tag.color)
                                Text(L.plural("tag_song_count", item.songCount)).font(.caption).foregroundStyle(Color.secondary)
                            }
                            Spacer()
                            Image(systemName: "chevron.forward").font(.footnote.bold()).foregroundStyle(.tertiary).accessibilityHidden(true)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityHint(L.s("action_edit_tag", item.tag.name))
                    // not `role: .destructive`, which would take the row away before the user has confirmed
                    .swipeActions {
                        Button(L.s("generic_action_delete"), systemImage: "trash") { deleting = item.tag }.tint(.red)
                    }
                    .contextMenu {
                        Button(L.s("generic_action_delete"), systemImage: "trash", role: .destructive) { deleting = item.tag }
                    }
                }
            }
            .navigationTitle(L.s("action_manage_tags"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(L.s("generic_action_done")) { dismiss() } }
            }
            .sheet(item: $editing) { tag in
                EditTagSheet(tag: tag, mergeTarget: { state.mergeTarget(tagId: tag.tagId, name: $0) }) {
                    viewModel.update(tagId: tag.tagId, name: $0, color: $1)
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

/// Asks for a tag's name and color; if there's already another tag of that name, it offers to combine them instead
private struct EditTagSheet: View {
    let tag: SongTag
    /// The tag that already has the name
    let mergeTarget: (String) -> SongTag?
    let onSave: (_ name: String, _ color: String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @State private var color: String
    @FocusState private var focused: Bool

    init(tag: SongTag, mergeTarget: @escaping (String) -> SongTag?, onSave: @escaping (_ name: String, _ color: String) -> Void) {
        self.tag = tag
        self.mergeTarget = mergeTarget
        self.onSave = onSave
        _name = State(initialValue: tag.name)
        _color = State(initialValue: tag.color)
    }

    var body: some View {
        let target = mergeTarget(name)
        let clean = SongTag.cleanName(name)
        let canSave = !clean.isEmpty && (clean != tag.name || color != tag.color)
        NavigationStack {
            Form {
                Section {
                    TextField(L.s("title_edit_tag"), text: $name)
                        .focused($focused)
                        .submitLabel(.done)
                        // combining can't be undone, so it takes the button that says so
                        .onSubmit { if canSave && target == nil { save() } }
                        .onChange(of: name) { _, typed in
                            if typed.utf16.count > SongTag.maxNameLength { name = SongTag.cleanName(typed) }
                        }
                } footer: {
                    if let target { Text(L.s("tag_combine_message", target.name)) }
                }
                Section {
                    if let target {
                        // the other tag's color is the one that stays, so there's none to choose
                        TagLabel(name: target.name, color: target.color)
                    } else {
                        TagLabel(name: clean.isEmpty ? tag.name : clean, color: color)
                        TagColorPicker(color: $color)
                    }
                }
            }
            .navigationTitle(L.s("title_edit_tag"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("generic_action_cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s(target == nil ? "generic_action_save" : "action_combine_tags"), action: save).disabled(!canSave)
                }
            }
            .onAppear { focused = true }
        }
        .presentationDetents([.medium, .large])
    }

    private func save() {
        onSave(name, color)
        dismiss()
    }
}

/// The last item of a menu of tags, which opens the list to change and delete them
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
    /// Opens the list to change and delete tags in while `isPresented`
    func manageTagsSheet(isPresented: Binding<Bool>) -> some View { modifier(ManageTagsModifier(isPresented: isPresented)) }
}
