import SharedStubs
import SwiftUI

/// Asks whether to write a new version of the song from this tab or, less prominently, fix the tab itself, saying what
/// `limit` allows (`EditTabChoiceDialog.kt`)
struct NewVersionOrFixSheet: View {
    let limit: FixLimit
    let onNewVersion: () -> Void
    /// Fix the tab, or nil if it can't be
    let onFix: (() -> Void)?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text(L.s("description_make_your_own"))
                    Button(action: onNewVersion) {
                        Text(L.s("title_new_version")).frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.tintProminent)
                    .controlSize(.large)
                    if let onFix {
                        Button(action: onFix) {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(L.s("action_fix_for_everyone")).font(.subheadline.weight(.semibold)).foregroundStyle(.tint)
                                Text(L.s(limit.descriptionKey)).font(.footnote).foregroundStyle(.secondary)
                            }
                            .multilineTextAlignment(.leading)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding()
            }
            .navigationTitle(L.s("title_make_your_own"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

/// Says above a fix's editor what `limit` lets it change, and offers to make it a new version instead (`FixReminderCard.kt`)
struct FixReminderCard: View {
    let limit: FixLimit
    let onMakeNewVersion: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(L.s("title_fix_reminder")).font(.footnote.weight(.semibold))
            Text(L.s(limit.reminderKey)).font(.footnote)
            Button(L.s("action_preference_new_version"), action: onMakeNewVersion).font(.footnote.weight(.semibold))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(.quaternary.opacity(0.5), in: RoundedRectangle(cornerRadius: 12))
    }
}

private extension FixLimit {
    /// What a fix may change, for the sheet
    var descriptionKey: String {
        switch self {
        case .anyMistake: "description_fix_any_mistake"
        case .textOnly: "description_fix_text_only"
        case .obviousTypos: "description_fix_obvious_typos"
        case .detailsOnly: "description_fix_details_only"
        case .noLimit: "description_fix_no_limit"
        }
    }

    /// What a fix may change, for the card
    var reminderKey: String {
        switch self {
        case .anyMistake: "message_fix_reminder_any_mistake"
        case .textOnly: "message_fix_reminder_text_only"
        case .obviousTypos: "message_fix_reminder_obvious_typos"
        case .detailsOnly: "message_fix_reminder_details_only"
        case .noLimit: "message_fix_reminder_no_limit"
        }
    }
}

#Preview("Sheet") { NewVersionOrFixSheet(limit: .anyMistake, onNewVersion: {}, onFix: {}) }

#Preview("Card") { FixReminderCard(limit: .textOnly, onMakeNewVersion: {}).padding() }
