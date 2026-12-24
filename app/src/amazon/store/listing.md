# Amazon Appstore listing

What to enter for the Fire TV app in the [Amazon developer console](https://developer.amazon.com/apps-and-games/console/apps/list.html), in the console's order. RELEASING.md, "Fire TV (Amazon Appstore)", has the steps around it. Amazon rejects HTML in the texts, and its rules forbid pointing to other ways to pay, so don't mention where Tabs Lite Pro is sold.

## 1. General information

- **App title:** Tabs Lite
- **App SKU:** com.gbros.tabslite
- **Category:** Music (whichever subcategory fits instruments or reference best)
- **Language:** English (U.S.)
- **Support contact:** support@tabslite.com, https://tabslite.com

## 2. Store listing

**Display title:** Tabs Lite

**Short description** (Fire TV shows only the first 200 characters):

> Guitar, bass, ukulele and drum tabs and chords on your TV. Search over a million tabs, change the key, and let the page scroll by itself while you play. Free, with no ads.

**Long description:**

> Guitar, bass, ukulele and drum tabs and chords on the biggest screen in the house. Free, with no ads.
>
> Search for a song or an artist with your remote, read the tab from across the room, and let it scroll by itself at your speed while you play.
>
> Change the key of any song with one button, simplify hard chords, and see how to finger a chord by choosing its name.
>
> Save favorites and make playlists for practice or a gig. They stay on your TV, so you can open them without an internet connection.
>
> No account is needed. With a free account you can also rate tabs. If your account has Tabs Lite Pro, your favorites and playlists sync to your TV, and you can show tabs on it from your phone.

**Product feature bullets:**

> Over a million tabs and chords for guitar, bass, ukulele and drums
> Change the key of any song with one button
> Autoscroll at the speed you play
> Favorites and playlists that work offline
> Free, with no ads and no account needed

**Keywords:** guitar tabs, chords, guitar, ukulele, bass, drums, songbook, transpose, tablature, sheet music

**Images, Fire TV tab:**

| Field            | File                                   |
|------------------|----------------------------------------|
| App icon         | `firetv-icon-1280x720.png`             |
| Screenshots      | `screenshots/01.png`, `02.png`, `03.png` |
| Background image | `background-1920x1080.png`             |

**Images, Tablet tab** (also used on Amazon's website, so fill it in if the console asks): `icon-114.png`, `icon-512.png` and the same screenshots.

## 3. Pricing and availability

- **Price:** Free
- **Countries:** all, as on Google Play
- **Target audience:** not designed for children (16 and over). The privacy policy says the app isn't meant for anyone under 18.

## 4. Policy and compliance

**Content rating.** None for all the subjects except **Profanity**: mild or infrequent, as some songs' lyrics have it. Under additional information:

- Account creation or personal information: **yes** (an optional account, with an email address)
- User-generated content: **yes** (tabs are written by users, and moderated)
- Advertisements, gambling, location: **no**

**User data privacy.** Collects or transfers user data: **yes**. Privacy policy: https://tabslite.com/privacy. For the questionnaire, what the Fire TV app sends:

| Data                                       | When                                | Why                       | Linked to the user |
|--------------------------------------------|-------------------------------------|---------------------------|--------------------|
| Email address, account ID                  | Only when signed in                 | Account                   | Yes                |
| Favorites, playlists, ratings, notes       | Only when signed in (sync with Pro) | App features              | Yes                |
| Crash reports and logs (Sentry)            | Always                              | Fixing problems           | By account ID, when signed in |
| Performance data and usage statistics (Sentry) | Always                          | Fixing and improving the app | No              |
| Searches, and counts of songs opened       | Always                              | App features              | No                 |

Nothing is sold or used for advertising. An account can be deleted in the app or at https://tabslite.com.

## 5. Release details

- **App file:** `tabslite-amazon-<version>.apk` from the GitHub Release, newer than 5.0.9. Up to 5.0.9 it links to buying Pro on the website, which Amazon doesn't allow.
- **Apply Amazon DRM:** No
- **Supported devices:** Amazon Fire TV only. Remove Fire tablets and Automotive if they're listed.
- **Release date:** leave empty, to publish once it's approved
- **Export compliance:** the app only uses standard encryption (HTTPS)

**Testing instructions:**

> Everything works with the Fire TV remote and without signing in. To try it: open Popular and choose a song, or search for one. On a tab, use + and - to change the key, and the play button to scroll by itself.
>
> Signing in is optional (menu, Account): the TV shows a code to enter at tabslite.com/tv on a phone or computer, where signing in is free with a Google account or an email link.
>
> The app has nothing to buy. Showing tabs on the TV from a phone needs the Tabs Lite app on an Android phone on the same Wi-Fi, signed in to an account with Tabs Lite Pro.
>
> The app plays no music or video. The microphone permission is for the instrument tuner, which is hidden on devices without a microphone.
