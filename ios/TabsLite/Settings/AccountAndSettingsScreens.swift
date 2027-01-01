import CryptoKit
import SharedStubs
#if !FREE
import StoreKit
#endif
import SwiftUI

/// Advanced settings (`AdvancedSettingsScreen.kt`).
struct AdvancedSettingsScreen: View {
    let viewModel: any AdvancedSettingsViewModeling
    @Environment(Router.self) private var router

    /// What was just tapped that needs Pro (the key of a string), or nil
    @State private var proNeeded: String?
    /// Does what was just tapped, once the user signs in to an account with Pro
    @State private var onUnlocked: () -> Void = {}
    /// Whether the question whether to clear the play history is shown
    @State private var asksToClearHistory = false

    /// The searches the Search tab lists (`RecentSearches`), cleared with the play history
    @AppStorage(RecentSearches.key) private var recentSearches = ""

    private var state: AdvancedSettingsUiState { viewModel.state }

    /// Whether there's anything to clear
    private var hasHistory: Bool { state.hasPlayHistory || !recentSearches.isEmpty }

    var body: some View {
        Form {
            Section {
                // it needs an account, which turning it on asks for
                Toggle(L.s("smart_scroll_title"), isOn: Binding(
                    get: { state.autoscrollMode == .followChords },
                    set: { viewModel.setAutoscrollMode(mode: $0 ? .followChords : .timed) }
                ))
            } footer: {
                Text(L.s("smart_scroll_description"))
            }

            immersiveModeSection

            // Pro settings: without Pro they stay at their defaults, and changing one says it needs Pro. An edition without
            // Pro leaves them out.
            if state.showProSettings {
                autoscrollSection
                pageTurnerSection
            }

            Section {
                Picker(selection: Binding(get: { state.chordNotation }, set: { viewModel.setChordNotation(notation: $0) })) {
                    ForEach(ChordNotation.allCases, id: \.self) { Text($0.label).tag($0) }
                } label: {
                    Text(L.s("chord_notation_title"))
                }
            } footer: {
                Text(L.s("chord_notation_description"))
            }

            Section {
                // turning it off asks whether to forget what's remembered too
                Toggle(L.s("play_history_title"), isOn: Binding(get: { state.keepPlayHistory }, set: { on in
                    viewModel.setKeepPlayHistory(on: on)
                    if !on, hasHistory { asksToClearHistory = true }
                }))
                Button(L.s("play_history_clear")) { asksToClearHistory = true }
                    .disabled(!hasHistory)
            } footer: {
                Text(L.s("ios_play_history_description"))
            }
            .alert(L.s("play_history_clear_confirm_title"), isPresented: $asksToClearHistory) {
                Button(L.s("generic_action_clear"), role: .destructive) {
                    viewModel.clearPlayHistory()
                    recentSearches = ""
                }
                Button(L.s("play_history_keep"), role: .cancel) {}
            } message: {
                Text(L.s("ios_play_history_clear_confirm_message"))
            }

            if state.showReviewEmails {
                Section {
                    Toggle(L.s("review_emails_title"), isOn: Binding(get: { state.reviewEmails == true }, set: { viewModel.setReviewEmails(on: $0) }))
                        .disabled(state.reviewEmails == nil)
                } footer: {
                    Text(L.s("review_emails_description"))
                }
                .alert(L.s("message_review_emails_failed"), isPresented: Binding(get: { state.reviewEmailsFailed }, set: { if !$0 { viewModel.onReviewEmailsFailureShown() } })) {
                    Button(L.s("generic_action_ok")) {}
                }
            }

            if state.showAdminMode {
                Section {
                    Toggle(L.s("admin_mode_title"), isOn: Binding(get: { state.adminMode }, set: { viewModel.setAdminMode(on: $0) }))
                } footer: {
                    Text(L.s("admin_mode_description"))
                }
            }
        }
        .readableWidth()
        .navigationTitle(L.s("advanced_settings_title"))
        .navigationBarTitleDisplayMode(.inline)
        .proNeededAlert($proNeeded, onGetPro: { router.push(.account) }, onUnlocked: { onUnlocked() })
        .signInPrompt(Binding(get: { state.asksToSignIn ? "smart_scroll_sign_in_prompt" : nil }, set: { if $0 == nil { viewModel.onSignInPromptClosed() } }))
        .onAppear { if LaunchArguments.current.sheet == .proNeeded { askForPro("message_page_turner_pro_needed") } }
    }

    /// Says that what was tapped needs Pro (`message`, the key of a string), and does `action` if the user signs in to an account that has it
    private func askForPro(_ message: String, then action: @escaping () -> Void = {}) {
        onUnlocked = action
        proNeeded = message
    }

    /// When the status bar and the toolbars are hidden on the tab screen; always needs Pro, and is left out of an edition without it
    private var immersiveModeSection: some View {
        Section {
            Picker(L.s("ios_full_screen_title"), selection: Binding(get: { state.immersiveMode }, set: { mode in
                if mode.needsPro && !state.isPlus {
                    askForPro("message_immersive_pro_needed") { viewModel.setImmersiveMode(mode: mode) }
                } else {
                    viewModel.setImmersiveMode(mode: mode)
                }
            })) {
                ForEach(ImmersiveMode.allCases.filter { state.proAvailable || !$0.needsPro }, id: \.self) { mode in
                    let locked = !state.isPlus && mode.needsPro
                    Group {
                        if locked {
                            Label(mode.label + " · " + L.s("plus_badge"), systemImage: "lock.fill")
                                .accessibilityLabel(mode.label + ", " + L.s("plus_setting_locked"))
                        } else {
                            Text(mode.label)
                        }
                    }
                    .tag(mode)
                }
            }
        } footer: {
            Text(L.s("ios_immersive_mode_description"))
        }
    }

    /// The autoscroll button's opacity (Pro)
    private var autoscrollSection: some View {
        Section {
            VStack(alignment: .leading, spacing: 6) {
                LabeledContent {
                    Text(L.s("autoscroll_button_opacity_percent", Int((state.autoscrollButtonOpacity * 100).rounded())))
                } label: {
                    HStack { Text(L.s("autoscroll_button_opacity_title")); ProBadge(isPlus: state.isPlus) }
                }
                Slider(value: Binding(get: { state.autoscrollButtonOpacity }, set: { viewModel.setAutoscrollButtonOpacity(opacity: $0) }), in: 0...1, step: 0.05)
                    .accessibilityLabel(L.s("autoscroll_button_opacity_title"))
                    .disabled(!state.isPlus)
                    .overlay {
                        // a disabled slider takes no taps, so this says why it's locked
                        if !state.isPlus {
                            Button { askForPro("message_button_opacity_pro_needed") } label: { Color.clear.contentShape(Rectangle()) }
                                .buttonStyle(.plain)
                                .accessibilityLabel(L.s("autoscroll_button_opacity_title") + ", " + L.s("plus_setting_locked"))
                        }
                    }
                Text(L.s("autoscroll_button_opacity_description")).font(.caption).foregroundStyle(.secondary)
            }
        }
    }

    /// The page turner (Pro)
    private var pageTurnerSection: some View {
        Section {
            Picker(selection: Binding(get: { state.pageTurnerMode }, set: { mode in
                if mode.needsPro && !state.isPlus {
                    askForPro("message_page_turner_pro_needed") { viewModel.setPageTurnerMode(mode: mode) }
                } else {
                    viewModel.setPageTurnerMode(mode: mode)
                }
            })) {
                ForEach(PageTurnerMode.allCases, id: \.self) { mode in
                    let locked = !state.isPlus && mode.needsPro
                    Group {
                        if locked {
                            Label(mode.label + " · " + L.s("plus_badge"), systemImage: "lock.fill")
                                .accessibilityLabel(mode.label + ", " + L.s("plus_setting_locked"))
                        } else {
                            Text(mode.label)
                        }
                    }
                    .tag(mode)
                }
            } label: {
                HStack { Text(L.s("page_turner_selection_title")); ProBadge(isPlus: state.isPlus) }
            }
        } footer: {
            Text(L.s("page_turner_setting_description"))
        }
    }
}

/// The account and Tabs Lite Pro (`AccountScreen.kt`): signing in with Apple, Google or an email link, and
/// buying Pro with StoreKit instead of Google Play. An edition without Pro only has the account.
struct AccountScreen: View {
    let viewModel: any AccountViewModeling
    /// Called once someone signs in, when the screen was opened to sign in for something else
    var onSignedIn: (() -> Void)?
    @Environment(\.openURL) private var openURL
    @State private var confirmingDelete = false
    /// Whether the system's sheet to change or cancel the subscription is shown
    @State private var managingSubscription = false
    @State private var contactingSupport = false
    @State private var removingPasskey: PasskeyItem?

    private var state: AccountUiState { viewModel.state }

    /// Whether there's an App Store subscription, which deleting the account wouldn't cancel. An edition without Pro can't say so.
    private var paysAppStore: Bool { state.proAvailable && (state.hasStoreSubscription || state.hasUnlinkedPurchase) }

    /// The ID of the row that deletes the account, to scroll to
    private static let deleteRow = "deleteAccount"

    var body: some View {
        ScrollViewReader { form(scroll: $0) }
    }

    /// The screen's content, which `scroll` can scroll
    private func form(scroll: ScrollViewProxy) -> some View {
        Form {
            if let email = state.signedInEmail {
                Section { Label(L.s("account_signed_in_as", email), systemImage: "person.crop.circle") }
            }
            if state.proAvailable {
                // signing in comes first, since subscribing needs it and the list of what Pro has would hide it
                if !state.isSignedIn {
                    signInReasonSection
                    signInSection
                }
                proSection
                if !state.isPlus { purchaseDetailsSection }
            } else {
                freeSection
                if !state.isSignedIn { signInSection }
            }
            if state.isSignedIn && state.arePasskeysAvailable { passkeysSection }
            if state.isSignedIn { accountActionsSection }
        }
        .readableWidth()
        .navigationTitle(L.s(state.proAvailable ? "ios_account_and_pro_title" : "ios_account_title"))
        .navigationBarTitleDisplayMode(.inline)
        .disabled(state.isBusy)
        // not while it's still busy: leaving the screen would cancel the end of signing in
        .onChange(of: state.isSignedIn && !state.isBusy) { _, isDone in if isDone { onSignedIn?() } }
        .overlay { if state.isBusy { ProgressView() } }
        .alert(L.s("error"), isPresented: Binding(get: { state.errorMessage != nil || state.purchaseFailed }, set: { if !$0 { viewModel.dismissError() } })) {
            Button(L.s("generic_action_dismiss"), role: .cancel) { viewModel.dismissError() }
        } message: {
            Text(state.errorMessage ?? L.s("ios_plus_purchase_failed"))
        }
        .alert(L.s("ios_restore_nothing_title"), isPresented: Binding(get: { state.nothingToRestore }, set: { if !$0 { viewModel.dismissError() } })) {
            Button(L.s("generic_action_dismiss"), role: .cancel) { viewModel.dismissError() }
        } message: {
            Text(L.s("ios_restore_nothing_message"))
        }
        .alert(L.s("passkeys_remove_title"), isPresented: Binding(get: { removingPasskey != nil }, set: { if !$0 { removingPasskey = nil } }), presenting: removingPasskey) { passkey in
            Button(L.s("generic_action_delete"), role: .destructive) { viewModel.removePasskey(id: passkey.id) }
            Button(L.s("generic_action_close"), role: .cancel) {}
        } message: { passkey in
            Text(L.s("passkeys_remove_message", passkey.name))
        }
        .subscriptionsSheet(isPresented: $managingSubscription)
        .sheet(isPresented: $contactingSupport) {
            FeedbackSheet(title: L.s("account_action_contact_support")) { viewModel.sendFeedback(message: $0, email: $1) }
        }
        .userMessage(state.userMessage, onShown: viewModel.onUserMessageShown)
        .task {
            guard LaunchArguments.current.sheet == .deleteAccount else { return }
            // the dialog can't open before its row is built, which takes scrolling to it once the form is laid out
            try? await Task.sleep(for: .milliseconds(500))
            scroll.scrollTo(Self.deleteRow, anchor: .bottom)
            try? await Task.sleep(for: .milliseconds(500))
            confirmingDelete = true
        }
    }

    /// What the screen starts with in an edition without Pro: what an account is for, or for a Pro subscriber, that
    /// Pro does nothing here. No price or link, which App Review would take for selling Pro outside the App Store.
    @ViewBuilder private var freeSection: some View {
        if state.hasUnavailablePro {
            Section { Text(L.s("ios_pro_unavailable")).font(.subheadline) }
        } else if !state.isSignedIn {
            Section { Text(L.s("ios_account_free_prompt")).font(.subheadline) }
        }
    }

    /// Above the ways to sign in: that accounts are free, or with a subscription already on this device, that signing in
    /// adds it to the account
    private var signInReasonSection: some View {
        Section {
            if state.hasUnlinkedPurchase {
                Text(L.s("plus_finish_setup")).font(.subheadline)
            } else {
                VStack(alignment: .leading, spacing: 6) {
                    Text(L.s("account_free_title")).font(.title2.bold())
                    Text(L.s("account_free_prompt")).font(.subheadline)
                }
                .padding(.vertical, 4)
            }
            if let until = state.proSponsoredUntil {
                Text(L.s("sponsor_sign_in_to_get", until.formatted(date: .long, time: .omitted))).font(.subheadline)
            }
        }
    }

    /// That Pro is sponsored until `until`, for everyone or for this account, and by whom, if there are names to show
    private func sponsored(until: Date) -> String {
        let end = until.formatted(date: .long, time: .omitted)
        if state.proSponsors.isEmpty { return L.s(state.isProSponsoredForAccount ? "sponsor_active_account" : "sponsor_active", end) }
        return L.s(state.isProSponsoredForAccount ? "sponsor_active_account_by" : "sponsor_active_by", SponsorNoticeModifier.names(state.proSponsors), end)
    }

    /// What Pro adds, a line each
    private var benefits: some View {
        ForEach(PlusBenefits.keys, id: \.self) { key in
            Label(L.s(key), systemImage: "checkmark.circle.fill")
                .font(.subheadline)
                .labelStyle(BenefitLabelStyle())
        }
    }

    private var proSection: some View {
        Section {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text(L.s("plus_title")).font(.title2.bold())
                    if state.isPlus { ProBadge(isPlus: true) }
                }
                if state.isPlus {
                    if let until = state.proSponsoredUntil {
                        Text(sponsored(until: until))
                    } else if state.plusHasNoEndDate {
                        Text(L.s("account_plus_active_no_end_date"))
                    } else if let expires = state.plusExpiresAt {
                        Text(L.s("account_plus_active", expires.formatted(date: .long, time: .omitted)))
                    }
                } else if state.isSignedIn && state.hasUnlinkedPurchase {
                    // the subscription on this device is being added to the account (the link state below)
                    EmptyView()
                } else {
                    if state.isSignedIn {
                        Text(L.s("account_plus_inactive")).font(.subheadline).foregroundStyle(.secondary)
                    }
                    Text(L.s("plus_intro")).font(.subheadline)
                    benefits
                }
            }
            .padding(.vertical, 4)

            if state.isPlus {
                DisclosureGroup(L.s("sponsor_notice_whats_included")) { benefits }
            }

            // subscribing happens after signing in, so the purchase belongs to the account
            if state.isSignedIn && !state.isPlus {
                if state.hasUnlinkedPurchase {
                    // already bought on this device: it's being added to the account, so not offered again
                    EmptyView()
                } else if let price = state.plusPrice {
                    Button {
                        viewModel.subscribe(monthly: false)
                    } label: {
                        Text(L.s("plus_action_subscribe", price))
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.tintProminent)
                    .listRowSeparator(.hidden, edges: .bottom)
                    if let monthlyPrice = state.plusMonthlyPrice {
                        Button {
                            viewModel.subscribe(monthly: true)
                        } label: {
                            Text(L.s("plus_action_subscribe_monthly", monthlyPrice))
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.bordered)
                    }
                } else {
                    // the App Store didn't give the price (offline, or no App Store account)
                    Text(L.s("ios_plus_purchase_unavailable")).font(.footnote).foregroundStyle(.secondary)
                }
            }
            // a manual grant has nothing for the App Store to manage
            if state.hasStoreSubscription || (state.isSignedIn && !state.isPlus && state.hasUnlinkedPurchase) {
                Button(L.s("account_action_manage_subscription")) { managingSubscription = true }
            }
            switch state.linkState {
            case .linking: Label(L.s("account_linking"), systemImage: "arrow.triangle.2.circlepath")
            // a subscription on this device waiting to be added to the account shows as being set up, as on Android
            case .idle where state.isSignedIn && !state.isPlus && state.hasUnlinkedPurchase:
                Label(L.s("account_linking"), systemImage: "arrow.triangle.2.circlepath")
            case .failed:
                VStack(alignment: .leading) {
                    Text(L.s("account_link_failed")).foregroundStyle(.red)
                    Button(L.s("account_action_retry")) { viewModel.retryLink() }
                }
            case .belongsToAnotherAccount: Text(L.s("ios_account_link_other_account")).foregroundStyle(.red)
            case .idle, .linked: EmptyView()
            }
        }
    }

    /// What App Review asks for beside a subscription (guidelines 3.1.1 and 3.1.2): that it renews, restoring one bought
    /// before, and the terms and privacy policy. The terms are Apple's standard ones, which apply to purchases unless App Store Connect has our own.
    private var purchaseDetailsSection: some View {
        Section {
            Button { viewModel.restorePurchases() } label: { ActionRowLabel(L.s("ios_restore_purchases"), systemImage: "arrow.clockwise") }
            Link(destination: URL(string: "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/")!) {
                ActionRowLabel(L.s("ios_terms_of_use"), systemImage: "doc.text")
            }
            Link(destination: URL(string: "https://tabslite.com/privacy")!) {
                ActionRowLabel(L.s("feedback_privacy_policy"), systemImage: "hand.raised")
            }
        } footer: {
            if let terms = state.subscriptionTerms { Text(terms) }
        }
    }

    private var signInSection: some View {
        SignInSection(
            viewModel: viewModel,
            arePasskeysAvailable: state.arePasskeysAvailable,
            emailLinkSentTo: state.emailLinkSentTo,
            onFinishEmailSignIn: state.needsEmailToFinishSignIn ? { viewModel.finishEmailSignIn(email: $0) } : nil
        )
    }

    /// The account's passkeys, with adding and removing them
    private var passkeysSection: some View {
        Section {
            if state.passkeysFailed { Text(L.s("passkeys_load_failed")).foregroundStyle(.red) }
            ForEach(state.passkeys ?? []) { passkey in
                VStack(alignment: .leading) {
                    Text(passkey.name)
                    Text(passkeyDates(passkey)).font(.caption).foregroundStyle(.secondary)
                }
                .swipeActions {
                    // not `.destructive`, which takes the row away before the question is answered
                    Button(L.s("generic_action_delete"), systemImage: "trash") { removingPasskey = passkey }.tint(.red)
                }
            }
            Button(L.s("passkeys_action_add")) { viewModel.addPasskey() }
        } header: {
            Text(L.s("passkeys_title"))
        } footer: {
            Text(L.s("ios_passkeys_about"))
        }
    }

    private func passkeyDates(_ passkey: PasskeyItem) -> String {
        let added = passkey.createdAt.formatted(date: .long, time: .omitted)
        guard let used = passkey.lastUsedAt else { return L.s("passkeys_added", added) }
        return L.s("passkeys_added_and_used", added, used.formatted(date: .long, time: .omitted))
    }

    /// Priority support, signing out and deleting the account
    private var accountActionsSection: some View {
        Section {
            // priority support is a Pro benefit, so only Pro accounts get the buttons (as on Android)
            if state.isPlus {
                Button(L.s("account_action_contact_support")) { contactingSupport = true }
                Button(L.s("account_action_email_support", "support@tabslite.com")) {
                    if let url = URL(string: "mailto:support@tabslite.com") { openURL(url) }
                }
            }
            Button(L.s("account_action_sign_out")) { viewModel.signOut() }
            Button(L.s("account_action_delete"), role: .destructive) { confirmingDelete = true }
                .id(Self.deleteRow)
                // on the button rather than the form, since the dialog points at what it's attached to
                .confirmationDialog(L.s("account_delete_confirm_title"), isPresented: $confirmingDelete, titleVisibility: .visible) {
                    Button(L.s("account_action_delete"), role: .destructive) { viewModel.deleteAccount() }
                    if paysAppStore { Button(L.s("account_action_manage_subscription")) { managingSubscription = true } }
                } message: {
                    Text(L.s(paysAppStore ? "ios_account_delete_confirm_message_app_store" : "ios_account_delete_confirm_message"))
                }
        }
    }
}

private extension View {
    /// The system's sheet to change or cancel the App Store subscription; the free edition has none, or StoreKit
    @ViewBuilder func subscriptionsSheet(isPresented: Binding<Bool>) -> some View {
        #if FREE
        self
        #else
        manageSubscriptionsSheet(isPresented: isPresented)
        #endif
    }
}

private struct BenefitLabelStyle: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            configuration.icon.foregroundStyle(.tint)
            configuration.title
        }
    }
}

/// A random nonce for Sign in with Apple: the request carries its SHA-256, Firebase checks the raw value
enum AppleNonce {
    static func make() -> (raw: String, hashed: String) {
        let characters = Array("0123456789ABCDEFGHIJKLMNOPQRSTUVXYZabcdefghijklmnopqrstuvwxyz-._")
        let raw = String((0..<32).map { _ in characters[Int.random(in: 0..<characters.count)] })
        return (raw, sha256(raw))
    }

    static func sha256(_ input: String) -> String {
        SHA256.hash(data: Data(input.utf8)).map { String(format: "%02x", $0) }.joined()
    }
}

#if DEBUG
#Preview("Account") {
    NavigationStack { AccountScreen(viewModel: SampleViewModelFactory.shared.account()) }
}

#Preview("Advanced settings") {
    NavigationStack { AdvancedSettingsScreen(viewModel: SampleViewModelFactory.shared.advancedSettings()) }.environment(Router())
}
#endif
