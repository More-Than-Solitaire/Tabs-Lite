import AuthenticationServices
import CryptoKit
import SharedStubs
import SwiftUI

/// Advanced settings (`AdvancedSettingsScreen.kt`).
struct AdvancedSettingsScreen: View {
    let viewModel: any AdvancedSettingsViewModeling
    @Environment(Router.self) private var router

    /// Whether the question whether to clear the play history is shown
    @State private var asksToClearHistory = false

    private var state: AdvancedSettingsUiState { viewModel.state }

    var body: some View {
        Form {
            Section {
                Picker(L.s("ios_appearance_title"), selection: Binding(get: { state.appTheme }, set: { viewModel.setAppTheme(theme: $0) })) {
                    ForEach(ThemeSelection.allCases, id: \.self) { Text($0.label).tag($0) }
                }
                // chord following is a beta for signed-in users, so the picker is locked until sign-in
                Picker(selection: Binding(get: { state.autoscrollMode }, set: { viewModel.setAutoscrollMode(mode: $0) })) {
                    ForEach(AutoscrollMode.allCases, id: \.self) { Text($0.label).tag($0) }
                } label: {
                    VStack(alignment: .leading) {
                        Text(L.s("autoscroll_mode_selection_title"))
                        // what the chosen mode does; the beta's name says it's one
                        Text(state.autoscrollMode == .followChords ? L.s("smart_scroll_description") : state.autoscrollMode.detail)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
                .disabled(!state.signedIn)
                if !state.signedIn {
                    Button(L.s("smart_scroll_sign_in")) { router.push(.signIn) }
                }
            }

            immersiveModeSection

            // Pro settings: without Pro they're disabled at their defaults, and a button gets Pro. An
            // edition without Pro leaves them out.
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
                    if !on, state.hasPlayHistory { asksToClearHistory = true }
                }))
                Button(L.s("play_history_clear")) { asksToClearHistory = true }
                    .disabled(!state.hasPlayHistory)
            } footer: {
                Text(L.s("play_history_description"))
            }
            .alert(L.s("play_history_clear_confirm_title"), isPresented: $asksToClearHistory) {
                Button(L.s("generic_action_clear"), role: .destructive) { viewModel.clearPlayHistory() }
                Button(L.s("play_history_keep"), role: .cancel) {}
            } message: {
                Text(L.s("play_history_clear_confirm_message"))
            }

            if state.showAdminMode {
                Section {
                    Toggle(L.s("admin_mode_title"), isOn: Binding(get: { state.adminMode }, set: { viewModel.setAdminMode(on: $0) }))
                } footer: {
                    Text(L.s("admin_mode_description"))
                }
            }

            Section {
                Link(destination: URL(string: "https://tabslite.com/dmca")!) {
                    VStack(alignment: .leading) {
                        Text(L.s("advanced_settings_copyright")).foregroundStyle(Color.primary)
                        Text(L.s("advanced_settings_copyright_description")).font(.caption).foregroundStyle(Color.secondary)
                    }
                }
            }
        }
        .readableWidth()
        .navigationTitle(L.s("advanced_settings_title"))
        .navigationBarTitleDisplayMode(.inline)
    }

    /// When the status bar and the toolbars are hidden on the tab screen; always needs Pro, and is left out of an edition without it
    private var immersiveModeSection: some View {
        Section {
            Picker(L.s("immersive_mode_title"), selection: Binding(get: { state.immersiveMode }, set: { viewModel.setImmersiveMode(mode: $0) })) {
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
                    .disabled(locked)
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
                Text(L.s("autoscroll_button_opacity_description")).font(.caption).foregroundStyle(.secondary)
            }
            if !state.isPlus {
                Button(L.s("plus_action_get")) { router.push(.account) }
            }
        }
    }

    /// The page turner (Pro)
    private var pageTurnerSection: some View {
        Section {
            Picker(selection: Binding(get: { state.pageTurnerMode }, set: { viewModel.setPageTurnerMode(mode: $0) })) {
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
                    .disabled(locked)
                }
            } label: {
                HStack { Text(L.s("page_turner_selection_title")); ProBadge(isPlus: state.isPlus) }
            }
            if !state.isPlus {
                Button(L.s("plus_action_get")) { router.push(.account) }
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
    @State private var email = ""
    @State private var confirmingDelete = false
    @State private var showingBenefits = false
    @State private var contactingSupport = false
    @State private var removingPasskey: PasskeyItem?
    @State private var appleNonce = ""
    @Environment(\.colorScheme) private var colorScheme

    private var state: AccountUiState { viewModel.state }

    var body: some View {
        Form {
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
            if state.isSignedIn { signedInSection }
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
        .confirmationDialog(L.s("account_delete_confirm_title"), isPresented: $confirmingDelete, titleVisibility: .visible) {
            Button(L.s("account_action_delete"), role: .destructive) { viewModel.deleteAccount() }
        } message: {
            Text(L.s(state.proAvailable ? "account_delete_confirm_message" : "ios_account_delete_confirm_message_free"))
        }
        .alert(L.s("passkeys_remove_title"), isPresented: Binding(get: { removingPasskey != nil }, set: { if !$0 { removingPasskey = nil } }), presenting: removingPasskey) { passkey in
            Button(L.s("generic_action_delete"), role: .destructive) { viewModel.removePasskey(id: passkey.id) }
            Button(L.s("generic_action_close"), role: .cancel) {}
        } message: { passkey in
            Text(L.s("passkeys_remove_message", passkey.name))
        }
        .alert(L.s("plus_title"), isPresented: $showingBenefits) {
            Button(L.s("generic_action_close"), role: .cancel) {}
        } message: {
            Text(SponsorNoticeModifier.benefits)
        }
        .sheet(isPresented: $contactingSupport) {
            FeedbackSheet(title: L.s("account_action_contact_support"), defaultEmail: state.signedInEmail) { viewModel.sendFeedback(message: $0, email: $1) }
        }
        .userMessage(state.userMessage, onShown: viewModel.onUserMessageShown)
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
                    if state.plusHasNoEndDate {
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
                    ForEach(PlusBenefits.keys, id: \.self) { key in
                        Label(L.s(key), systemImage: "checkmark.circle.fill")
                            .font(.subheadline)
                            .labelStyle(BenefitLabelStyle())
                    }
                }
            }
            .padding(.vertical, 4)

            if state.isPlus {
                Button(L.s("sponsor_notice_whats_included")) { showingBenefits = true }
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
                Button(L.s("account_action_manage_subscription")) {
                    if let url = URL(string: "https://apps.apple.com/account/subscriptions") { openURL(url) }
                }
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
            case .belongsToAnotherAccount: Text(L.s("account_link_other_account")).foregroundStyle(.red)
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
        Section {
            SignInWithAppleButton(.signIn) { request in
                request.requestedScopes = [.email]
                let nonce = AppleNonce.make()
                appleNonce = nonce.raw
                request.nonce = nonce.hashed
            } onCompletion: { result in
                if case .success(let authorization) = result,
                   let credential = authorization.credential as? ASAuthorizationAppleIDCredential,
                   let token = credential.identityToken.flatMap({ String(data: $0, encoding: .utf8) }) {
                    viewModel.signInWithApple(idToken: token, rawNonce: appleNonce)
                }
            }
            .signInWithAppleButtonStyle(colorScheme == .dark ? .white : .black)
            // the style is only read when the button is made
            .id(colorScheme)
            .frame(height: 48)
            .listRowInsets(EdgeInsets())

            Button { viewModel.signInWithGoogle() } label: {
                Label {
                    Text(L.s("account_action_sign_in_google"))
                } icon: {
                    Image("GoogleLogo").resizable().scaledToFit().frame(width: 18, height: 18)
                }
                .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)

            if state.arePasskeysAvailable {
                Button { viewModel.signInWithPasskey() } label: {
                    Label(L.s("account_action_sign_in_passkey"), systemImage: "person.badge.key.fill").frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
            }

            if let sentTo = state.emailLinkSentTo {
                Text(L.s("account_email_link_sent", sentTo)).font(.footnote)
            }
            if state.needsEmailToFinishSignIn {
                Text(L.s("account_email_link_confirm_prompt")).font(.footnote)
            }
            TextField(L.s("account_email_label"), text: $email)
                .keyboardType(.emailAddress)
                .textContentType(.emailAddress)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            Button(state.needsEmailToFinishSignIn ? L.s("account_action_finish_sign_in") : L.s("account_action_send_email_link")) {
                state.needsEmailToFinishSignIn ? viewModel.finishEmailSignIn(email: email) : viewModel.sendEmailLink(email: email)
            }
            .disabled(!email.contains("@"))
            Text(L.s("terms_agree_sign_in")).font(.footnote)
            Link(L.s("terms_of_use"), destination: URL(string: "https://tabslite.com/terms")!).font(.footnote)
        } header: {
            Text(L.s("action_sign_in"))
        }
    }

    /// The account's passkeys, with adding and removing them
    private var passkeysSection: some View {
        Section {
            if state.passkeysFailed { Text(L.s("passkeys_load_failed")).foregroundStyle(.red) }
            ForEach(state.passkeys ?? []) { passkey in
                HStack {
                    VStack(alignment: .leading) {
                        Text(passkey.name)
                        Text(passkeyDates(passkey)).font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button(role: .destructive) { removingPasskey = passkey } label: { Image(systemName: "trash") }
                        .buttonStyle(.borderless)
                        .accessibilityLabel(L.s("passkeys_remove", passkey.name))
                }
            }
            Button(L.s("passkeys_action_add")) { viewModel.addPasskey() }
        } header: {
            Text(L.s("passkeys_title"))
        } footer: {
            Text(L.s("passkeys_about"))
        }
    }

    private func passkeyDates(_ passkey: PasskeyItem) -> String {
        let added = passkey.createdAt.formatted(date: .long, time: .omitted)
        guard let used = passkey.lastUsedAt else { return L.s("passkeys_added", added) }
        return L.s("passkeys_added_and_used", added, used.formatted(date: .long, time: .omitted))
    }

    private var signedInSection: some View {
        Section {
            if let email = state.signedInEmail {
                Text(L.s("account_signed_in_as", email))
            }
            // priority support is a Pro benefit, so only Pro accounts get the buttons (as on Android)
            if state.isPlus {
                Button(L.s("account_action_contact_support")) { contactingSupport = true }
                Button(L.s("account_action_email_support", "support@tabslite.com")) {
                    if let url = URL(string: "mailto:support@tabslite.com") { openURL(url) }
                }
            }
            Button(L.s("account_action_sign_out")) { viewModel.signOut() }
            Button(L.s("account_action_delete"), role: .destructive) { confirmingDelete = true }
        }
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

#Preview("Account") {
    NavigationStack { AccountScreen(viewModel: FakeAccountViewModel()) }
}

#Preview("Advanced settings") {
    NavigationStack { AdvancedSettingsScreen(viewModel: FakeAdvancedSettingsViewModel()) }.environment(Router())
}
