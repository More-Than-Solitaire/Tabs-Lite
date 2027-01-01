// Sample data for the fakes and previews: public domain songs, with chords, tablature and links.
import Foundation

public enum SampleData {
    static let day: Int64 = 86_400_000
    static let now: Int64 = 1_765_000_000_000

    public static let amazingGrace = """
    [Intro]
    [tab]{ch:G} {ch:C} {ch:G} {ch:D}[/tab]

    [Verse 1]
    [tab]A{ch:G}mazing grace, how {ch:C}sweet the {ch:G}sound
    That saved a wretch like {ch:D}me[/tab]
    [tab]I {ch:G}once was lost, but {ch:C}now am {ch:G}found
    Was {ch:Em}blind, but {ch:D}now I {ch:G}see[/tab]

    [Verse 2]
    [tab]'Twas {ch:G}grace that taught my {ch:C}heart to {ch:G}fear
    And grace my fears re{ch:D}lieved[/tab]
    [tab]How {ch:G}precious did that {ch:C}grace ap{ch:G}pear
    The {ch:Em}hour I {ch:D7}first be{ch:G}lieved[/tab]

    Play it slowly in 3/4, one strum per beat. A video of the strumming is at https://tabslite.com/help
    """

    public static let amazingGraceInD = """
    [Verse]
    [tab]A{ch:D}mazing grace, how {ch:G}sweet the {ch:D}sound
    That saved a wretch like {ch:A}me[/tab]
    [tab]I {ch:D}once was lost, but {ch:G}now am {ch:D}found
    Was {ch:Bm}blind, but {ch:A}now I {ch:D}see[/tab]
    """

    public static let amazingGraceUkulele = """
    [Verse]
    [tab]A{ch:C}mazing grace, how {ch:F}sweet the {ch:C}sound
    That saved a wretch like {ch:G}me[/tab]
    [tab]I {ch:C}once was lost, but {ch:F}now am {ch:C}found
    Was {ch:Am}blind, but {ch:G}now I {ch:C}see[/tab]
    """

    public static let scarboroughFair = """
    [Verse 1]
    [tab]{ch:Am}Are you going to {ch:G}Scarborough {ch:Am}Fair?[/tab]
    [tab]{ch:C}Parsley, {ch:Am}sage, rose{ch:C}mary and {ch:D}thyme[/tab]
    [tab]{ch:Am}Remember {ch:C}me to one who {ch:G}lives {ch:E}there[/tab]
    [tab]{ch:Am}She once was a {ch:G}true love of {ch:Am}mine[/tab]

    Fingerpick the {ch:Am} arpeggios: thumb on the bass string, then three fingers up.
    """

    public static let ohSusanna = """
    [Verse]
    [tab]I {ch:G}come from Alabama with a {ch:D}banjo on my knee[/tab]
    [tab]I'm {ch:G}going to Louisiana, my {ch:D}true love for to {ch:G}see[/tab]

    [Chorus]
    [tab]Oh, {ch:C}Susanna, oh don't you {ch:G}cry for me[/tab]
    [tab]For I {ch:G}come from Alabama with a {ch:D}banjo on my {ch:G}knee[/tab]
    """

    public static let greensleeves = """
    [Intro]
    [tab]   {ch:Am}                {ch:G}
    e|-------0-----1-0-----3-------|
    B|---1-----1-------1-------3---|
    G|-2---2-------------0---0-----|
    D|-----------------------------|
    A|-0---------------------------|
    E|---------------------3-------|[/tab]

    [tab]   {ch:Am}                {ch:E}
    e|-----0---------0-------------|
    B|-1-----1-0---1---1-0---------|
    G|-------------------------1---|
    D|-----------------------2-----|
    A|-0---------------------------|
    E|---------------------0-------|[/tab]

    Let the open strings ring. Tab by a Tabs Lite user; corrections welcome at www.tabslite.com
    """

    public static let homeOnTheRange = """
    [Verse]
    [tab]Oh {ch:G}give me a home where the {ch:C}buffalo roam[/tab]
    [tab]Where the {ch:G}deer and the antelope {ch:D}play[/tab]
    [tab]Where {ch:G}seldom is heard a {ch:C}discouraging word[/tab]
    [tab]And the {ch:G}skies are not {ch:D}cloudy all {ch:G}day[/tab]
    """

    public static let shenandoah = """
    [Verse]
    [tab]Oh {ch:D}Shenan{ch:G}doah, {ch:D}I long to {ch:Bm}see you[/tab]
    [tab]A{ch:G}way, you {ch:D}rolling {ch:A}river[/tab]
    """

    public static let wayfaringStranger = """
    [Verse]
    [tab]I am a {ch:Am}poor wayfaring stranger[/tab]
    [tab]While traveling {ch:Dm}through this world of {ch:Am}woe[/tab]
    [tab]Yet there's no {ch:Am}sickness, toil nor danger[/tab]
    [tab]In that bright {ch:Dm}world to {ch:E}which I {ch:Am}go[/tab]
    """

    public static let downToTheRiver = """
    [Verse]
    [tab]As I went {ch:G}down in the river to pray[/tab]
    [tab]Studying a{ch:C}bout that good old {ch:G}way[/tab]
    [tab]And who shall wear the starry crown[/tab]
    [tab]Good Lord, {ch:D}show me the {ch:G}way[/tab]
    """

    public static let wadeInTheWater = """
    [Chorus]
    [tab]{ch:Em}Wade in the water, wade in the {ch:B7}water, children[/tab]
    [tab]{ch:Em}Wade in the water, God's gonna {ch:B7}trouble the {ch:Em}water[/tab]
    """

    /// In a key full of barre chords, for the menu of easier keys
    public static let whenTheSaints = """
    [Verse]
    [tab]Oh when the {ch:B}saints go marching in[/tab]
    [tab]Oh when the saints go marching {ch:F#}in[/tab]
    [tab]Oh Lord I {ch:B}want to be in that {ch:E}number[/tab]
    [tab]When the {ch:B}saints go {ch:F#}marching {ch:B}in[/tab]
    """

    // MARK: sharing with people

    /// The uid of the signed-in account in the fakes
    public static let youUid = "you"

    /// The email address of that account
    public static let youEmail = "you@example.com"
    /// The name of that account, which joining with an invite suggests
    public static let youName = "Sam"

    /// The secret of the invites to `invitedTabId` and `choirPracticeId` (43 characters, like a real one)
    public static let inviteSecret = "fakeInviteSecret0123456789abcdefghijklmnopq"

    /// The private tab the signed-in account wrote and shares with people
    public static let myPrivateTabId = "sample-wayfaring-stranger"
    /// A private tab someone else wrote, which an invite link opens
    public static let invitedTabId = "sample-river-pray"

    public static let tabs: [Tab] = [
        Tab(tabId: myPrivateTabId, songId: "song-wayfaring-stranger", songName: "Wayfaring Stranger", artistName: "Traditional", artistId: "artist-traditional", type: "Chords", version: 1, date: now - 20 * day, status: Tab.statusPrivate, tonalityName: "Am", versionDescription: "My arrangement for the choir.", versionsCount: 1, difficulty: "novice", contributorUserId: youUid, contributorUserName: "you", content: wayfaringStranger, readers: [youUid, "uid-ada", "uid-grace"]),
        Tab(tabId: invitedTabId, songId: "song-river-pray", songName: "Down to the River to Pray", artistName: "Traditional", artistId: "artist-traditional", type: "Chords", version: 1, date: now - 12 * day, status: Tab.statusPrivate, tonalityName: "G", versionsCount: 1, difficulty: "novice", contributorUserId: "uid-ada", contributorUserName: "ada_sings", content: downToTheRiver, readers: ["uid-ada"]),
        Tab(tabId: "sample-wade-water", songId: "song-wade-water", songName: "Wade in the Water", artistName: "Traditional", artistId: "artist-traditional", type: "Chords", version: 1, date: now - 8 * day, status: Tab.statusPrivate, tonalityName: "Em", versionsCount: 1, difficulty: "novice", contributorUserId: "uid-ben", contributorUserName: "ben_bass", content: wadeInTheWater, readers: ["uid-ben"]),
        Tab(tabId: "sample-amazing-grace", songId: "song-amazing-grace", songName: "Amazing Grace", artistName: "John Newton", artistId: "artist-newton", type: "Chords", version: 1, votes: 1843, rating: 4.8, date: now - 400 * day, tonalityName: "G", versionDescription: "Simple open chords, good for beginners.", versionsCount: 4, difficulty: "novice", contributorUserName: "hymnbook", content: amazingGrace),
        Tab(tabId: "sample-amazing-grace-d", songId: "song-amazing-grace", songName: "Amazing Grace", artistName: "John Newton", artistId: "artist-newton", type: "Chords", version: 2, votes: 412, rating: 4.5, date: now - 300 * day, tonalityName: "D", versionDescription: "In D, for higher voices.", versionsCount: 4, difficulty: "novice", capo: 2, contributorUserName: "campfire_jo", content: amazingGraceInD),
        Tab(tabId: "sample-amazing-grace-uke", songId: "song-amazing-grace", songName: "Amazing Grace", artistName: "John Newton", artistId: "artist-newton", type: "Chords", instrument: "ukulele", version: 1, votes: 230, rating: 4.6, date: now - 200 * day, tonalityName: "C", versionsCount: 4, difficulty: "novice", tuning: "G C E A", contributorUserName: "ukelady", content: amazingGraceUkulele),
        Tab(tabId: "sample-amazing-grace-tab", songId: "song-amazing-grace", songName: "Amazing Grace", artistName: "John Newton", artistId: "artist-newton", type: "Tabs", version: 1, votes: 95, rating: 4.1, date: now - 100 * day, versionsCount: 4, difficulty: "intermediate", contributorUserName: "fingerstyle_sam", content: greensleeves),
        Tab(tabId: "sample-scarborough", songId: "song-scarborough", songName: "Scarborough Fair", artistName: "Traditional", artistId: "artist-traditional", type: "Chords", version: 1, votes: 2210, rating: 4.7, date: now - 500 * day, tonalityName: "Am", versionDescription: "Dorian feel; the E at the end of line 3 can be Em.", versionsCount: 1, difficulty: "intermediate", contributorUserName: "folkie", content: scarboroughFair),
        Tab(tabId: "sample-susanna", songId: "song-susanna", songName: "Oh! Susanna", artistName: "Stephen Foster", artistId: "artist-foster", type: "Chords", version: 1, votes: 977, rating: 4.4, date: now - 250 * day, tonalityName: "G", versionsCount: 1, difficulty: "novice", contributorUserName: "banjo_bill", content: ohSusanna),
        Tab(tabId: "sample-greensleeves", songId: "song-greensleeves", songName: "Greensleeves", artistName: "Traditional", artistId: "artist-traditional", type: "Tabs", version: 1, votes: 1504, rating: 4.9, date: now - 600 * day, tonalityName: "Am", versionsCount: 1, difficulty: "intermediate", contributorUserName: "fingerstyle_sam", content: greensleeves),
        Tab(tabId: "sample-home-range", songId: "song-home-range", songName: "Home on the Range", artistName: "Traditional", artistId: "artist-traditional", type: "Chords", version: 1, votes: 640, rating: 4.3, date: now - 150 * day, tonalityName: "G", versionsCount: 1, difficulty: "novice", contributorUserName: "cowpoke", content: homeOnTheRange),
        Tab(tabId: "sample-shenandoah", songId: "song-shenandoah", songName: "Shenandoah", artistName: "Traditional", artistId: "artist-traditional", type: "Chords", version: 1, votes: 820, rating: 4.6, date: now - 50 * day, tonalityName: "D", versionsCount: 1, difficulty: "novice", capo: 3, contributorUserName: "river_rat", content: shenandoah),
        Tab(tabId: "sample-when-the-saints", songId: "song-when-the-saints", songName: "When the Saints Go Marching In", artistName: "Traditional", artistId: "artist-traditional", type: "Chords", version: 1, votes: 310, rating: 4.2, date: now - 40 * day, tonalityName: "B", versionsCount: 1, difficulty: "intermediate", contributorUserName: "brass_bill", content: whenTheSaints),
    ]

    public static func tab(_ id: String) -> Tab? { tabs.first { $0.tabId == id } }

    // MARK: playlists

    // the IDs the playlists are online with, which are only shareable as 32 lowercase hex characters
    /// Shared with a link
    public static let campfireId = "ca3f0000000000000000000000000001"
    /// Shared with people (`sundayPracticeMembers`)
    public static let sundayPracticeId = "5da10000000000000000000000000002"
    /// Not shared
    public static let weddingSetId = "3edd0000000000000000000000000003"
    /// Someone else's, which they share with a link
    public static let folkNightId = "f01c0000000000000000000000000004"
    /// Someone else's, which they share with people, among them the signed-in account
    public static let bandSetlistId = "ba4d0000000000000000000000000005"
    /// Someone else's, which they share with people; an invite link opens it
    public static let choirPracticeId = "c4010000000000000000000000000006"

    /// The user's playlists
    public static let playlists: [Playlist] = [
        Playlist(playlistId: 1, title: "Campfire", dateCreated: now - 90 * day, dateModified: now - 2 * day, description: "Easy songs everyone knows", syncId: campfireId),
        Playlist(playlistId: 2, title: "Sunday practice with the whole band", dateCreated: now - 30 * day, dateModified: now - 10 * day, description: "Fingerpicking warm-ups", syncId: sundayPracticeId),
        Playlist(playlistId: 3, title: "Wedding set", dateCreated: now - 10 * day, dateModified: now - day, description: "", syncId: weddingSetId),
    ]

    /// Entries per playlist, in playlist order: (playlist ID, tab ID, transpose)
    public static let entries: [(Int, String, Int)] = [
        (Playlist.favoritesPlaylistId, "sample-amazing-grace", 0),
        (Playlist.favoritesPlaylistId, "sample-scarborough", 0),
        (Playlist.favoritesPlaylistId, "sample-greensleeves", 0),
        (Playlist.favoritesPlaylistId, "sample-shenandoah", 2),
        (Playlist.favoritesPlaylistId, myPrivateTabId, 0),
        (Playlist.topTabsPlaylistId, "sample-scarborough", 0),
        (Playlist.topTabsPlaylistId, "sample-amazing-grace", 0),
        (Playlist.topTabsPlaylistId, "sample-greensleeves", 0),
        (Playlist.topTabsPlaylistId, "sample-susanna", 0),
        (Playlist.topTabsPlaylistId, "sample-shenandoah", 0),
        (Playlist.topTabsPlaylistId, "sample-home-range", 0),
        (1, "sample-susanna", 0),
        (1, "sample-home-range", 0),
        (1, "sample-amazing-grace", -2),
        (2, "sample-greensleeves", 0),
        (2, "sample-scarborough", 0),
        (3, "sample-amazing-grace-d", 0),
    ]

    /// The searches the search bar can suggest
    public static let searches = ["amazing grace", "amazing grace chords", "scarborough fair", "shenandoah", "greensleeves tab"]

    /// The notes the sample account wrote, by their tabs' IDs
    public static let notes = ["sample-amazing-grace": "Slow down on the last line."]

    /// The tabs in Newly added, by ID, latest first
    public static let newlyAddedTabIds = ["sample-when-the-saints", "sample-shenandoah", "sample-home-range"]

    /// Songs opened, and played if they were, over the last days: tab ID, hours ago, and whether it was played
    public static let visits: [(tabId: String, hoursAgo: Double, played: Bool)] = [
        ("sample-amazing-grace", 2, true),
        ("sample-shenandoah", 5, false),
        ("sample-greensleeves", 26, true),
    ]

    /// The playlist online as `folkNightId`, with a song whose tab is gone
    public static let folkNight = SharedPlaylist.Snapshot(
        title: "Folk night",
        description: "Shared by a friend",
        entries: [
            .init(tabId: "sample-scarborough", transpose: 0, songName: "Scarborough Fair", artistName: "Traditional"),
            .init(tabId: "sample-susanna", transpose: 0, songName: "Oh! Susanna", artistName: "Stephen Foster"),
            .init(tabId: "sample-missing", transpose: 0, songName: "", artistName: ""),
        ]
    )

    /// Who the private tab `myPrivateTabId` is shared with
    public static let myPrivateTabReaders = [
        SharingRules.Access(uid: "uid-ada", name: "Ada", joinedAtMs: now - 10 * day),
        SharingRules.Access(uid: "uid-grace", name: "Grace", joinedAtMs: now - 3 * day, playlist: sundayPracticeId),
    ]

    /// Who the playlist `sundayPracticeId` is shared with
    public static let sundayPracticeMembers = [
        SharingRules.Access(uid: "uid-grace", name: "Grace", joinedAtMs: now - 5 * day),
        SharingRules.Access(uid: "uid-ben", name: "Ben", joinedAtMs: now - 4 * day),
    ]

    /// The playlist online as `bandSetlistId`, with a private tab its owner hasn't shared
    public static let bandSetlist = SharedPlaylist.Snapshot(
        title: "Band setlist",
        description: "Saturday's gig",
        entries: [
            .init(tabId: "sample-scarborough", transpose: 0, songName: "Scarborough Fair", artistName: "Traditional"),
            .init(tabId: "sample-wade-water", transpose: 0, songName: "Wade in the Water", artistName: "Traditional"),
            .init(tabId: "sample-shenandoah", transpose: 0, songName: "Shenandoah", artistName: "Traditional"),
        ]
    )

    /// The playlist online as `choirPracticeId`
    public static let choirPractice = SharedPlaylist.Snapshot(
        title: "Choir practice",
        description: "Thursday rehearsal",
        entries: [
            .init(tabId: "sample-amazing-grace", transpose: 0, songName: "Amazing Grace", artistName: "John Newton"),
            .init(tabId: "sample-home-range", transpose: 0, songName: "Home on the Range", artistName: "Traditional"),
        ]
    )
}
