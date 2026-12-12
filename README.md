# BYD app Morphe patches

[Morphe](https://morphe.software) patches for apps on **BYD head units** (DiLink), made for cars without Google
services.

| App | Patch | What it does |
|---|---|---|
| Google Maps Automotive | [Navigation voice engine](#navigation-voice-engine) | Speaks directions with the text-to-speech app you choose, such as SherpaTTS, instead of requiring Google's TTS app. |
| Google Maps Automotive | [Saved Home and Work](#saved-home-and-work) | "Navigate home" / "Navigate to work" from other apps goes to your saved Home or Work. |
| Google Maps Automotive | [Assistant Button](#assistant-button) | Maps' own Gemini button opens the [BYD Destroyer Assistant](https://github.com/darkfakinaway69/BYD-Destroyer-Assistant). |
| Google Maps Automotive | [Live card: Now playing](#live-card-now-playing) | Shows the song YouTube Music is playing on the map, with buttons and scrolling lyrics. |
| YouTube Music | [Live card: Now playing support](#live-card-now-playing-support) | Needed for **Live card: Now playing**: lets Maps connect to YouTube Music. |
| Files by Google | [MicroG-RE support](#files-by-google) | Runs without Google Play services, using MicroG-RE. |
| Files by Google | [USB Drives](#files-by-google) | Shows USB drives on Android 10 and 11 (BYD head units). |
| Files by Google | [Disable Recents](#files-by-google) | Removes the Recents row from the Browse screen. Off unless you select it. |
| Files by Google | [Disable Safe folder](#files-by-google) | Removes Safe folder from Browse, Settings and the file menus. Off unless you select it. |
| YouTube Music | [Assistant Autoplay](#assistant-autoplay) | Lets the [BYD Destroyer Assistant](https://github.com/darkfakinaway69/BYD-Destroyer-Assistant) play songs in the background, like native Google Assistant. |
| All three | [Patch log](#patch-log) | **For the developer only, don't select it.** |

How each patch works and its limits: [docs/DETAILS.md](docs/DETAILS.md).

## NOTE
Almost daily updates due to aggressive bug fixing and feature optimizations and additions
1. Google Maps Automotive + Youtube Music: Live card: Now playing - ongoing updates, main cause of daily updates
2. Files by Google: USB Drives - just recently started to work on Android 10 BYD Destroyer 05 Dilink 3.0
3. Files by Google: Disable Safe Folder - still not working
4. Others are fine and havent really encountered bugs. Please report immediately if you encounter one.

## FUTURE PLANS
1. Spotify support for Assistant Autoplay (need to test with different spotify versions including the already patched versions and automotive version)
2. Spotify support for Live card: Now playing (After I have finalized it for YouTube Music)

## INSTALLATION
1. In Morphe Manager, add this patch source: `https://github.com/darkfakinaway69/byd-app-morphe-patches`
2. Add any other source an app's section asks for, and patch the app in **expert mode** (Morphe Manager warns that
   the patches come from several sources: continue).

## Google Maps Automotive
### Navigation voice engine
Use it **with** [fangkampanat/google-maps-automotive-patches](https://github.com/fangkampanat/google-maps-automotive-patches),
**in place of** their **Navigation speech** patch.
1. Add both sources: this one and `https://github.com/fangkampanat/google-maps-automotive-patches`.
2. Select fangkampanat's patches **except Navigation speech**, and **Navigation voice engine** from this source.
3. In Maps' **Settings → Voice engine**: choose the engine (Maps restarts).
### Saved Home and Work
When the [BYD Destroyer Assistant](https://github.com/darkfakinaway69/BYD-Destroyer-Assistant) asks Maps to "navigate home" or "navigate to work", Maps goes to your saved Home or Work instead of
searching for places called "Home". Home and Work must be set in Maps.
### Assistant button
Maps' own **Gemini** button opens the
[BYD Destroyer Assistant](https://github.com/darkfakinaway69/BYD-Destroyer-Assistant). Maps normally shows that button
only with Google's car assistant; with this patch it shows while the BYD Destroyer Assistant is installed, in Maps'
own Gemini look instead of the old mic. It is always the last of Maps' round buttons, below the compass and the report
incident (warning) button.
### Live card: Now playing
A card on the map with the song YouTube Music is playing: its picture, title and artist, a wavy seek bar,
play/pause, previous and next, and the song's lyrics scrolling with it.

Also patch YouTube Music with [Live card: Now playing support](#live-card-now-playing-support), or the card stays
empty.

| Large | Small |
|---|---|
| ![Live card: Now playing, large](.github/assets/now-playing-card-large.webp) | ![Live card: Now playing, small](.github/assets/now-playing-card-small.webp) |

- It sits in the middle of the screen's height. **Tap** it to switch between large and small (once Small is on in
  Settings → Card size; Settings → Tap to change size turns tapping off).
- **Swipe** the large card sideways to switch its layout: the album art behind the whole card, or a square **cover**
  in the middle, the lyrics under it and the title under them. A row of dots at
  the top shows which layout is on; it fades away after a moment.
- It stays on the side away from Maps' buttons and cards, and keeps off Maps' panels and search results. Where there
  is no room, it turns small or closes, and opens again by itself when there is room.
- The **lyrics button** (lines icon) hides or shows the lyrics. The **X** closes the card.
- Closed, the card is a slim **bar** at the edge of the screen, in the middle of its height. **Pull** the bar toward
  the map (or tap it) to open the card. Android's back gesture is off over the bar, so the pull doesn't go back. The open card has the same bar on its
  map side: pull it toward the edge to close the card.
- Lyrics show three lines (two with the cover): the line being sung in bold at the top, the next ones dimmer under
  it. A long line that wraps takes two of them.
- Lyrics: from Morphe's **Third-party lyrics** in YouTube Music when it has them, else the lyrics YouTube Music itself
  shows.

**Settings → Live card: Now playing** (in Maps)

| Setting | Default | |
|---|---|---|
| Card size | Large | Which sizes a tap on the card switches between. With one, the card stays that size. |
| Tap to change size | On | Off: a tap on the card never changes its size. |
| Lyrics | Best available | **Best available**: Third-party lyrics, else YouTube Music's. **YouTube Music**: only YouTube Music's own. **Third-party lyrics**: only Morphe's. |
| Album art | Background | **Background**: the picture fills the card. **Cover**: a square cover at the top, lyrics under it. Swiping the large card sideways changes it too. |
| Move the map aside | On | The map moves so the car stays in view beside the open card. Off: the card can cover the car. |

**Patch options**

| Option | Default | |
|---|---|---|
| Lyrics | On | Off: no lyrics and no lyrics button. |
| Music apps | empty | Empty: YouTube Music. Otherwise the apps' **package names** (not their names), separated by commas, for example `com.google.android.apps.youtube.music, com.spotify.music`. With more than one, the card shows the app that is playing. |

## Files by Google

Install **MicroG-RE** ([MorpheApp/MicroG-RE](https://github.com/MorpheApp/MicroG-RE)) first, then patch Files by Google
with both patches. **Disable Recents** and **Disable Safe folder** are optional: select them if you want them.

- **MicroG-RE support**: runs without Google Play services. The patched app replaces the original (uninstall the
  original first if Android refuses).
- **USB drives**: the drive appears under **USB storage**; Files asks once for access to it. To eject, use the car's
  settings or just unplug it.
- **Disable Recents**: the Browse screen no longer shows the Recents row of recently added and opened files.
- **Disable Safe folder**: no Safe folder card in Browse's Collections, no Safe folder row in Settings, and no "Move
  to Safe folder", "Move out of Safe folder" or "Show/Hide Safe folder" in the menus. Files already in Safe folder
  stay there: move them out before patching if you want them.

## YouTube Music

### Live card: Now playing support

Needed for **Live card: Now playing** in Maps. Nothing changes in YouTube Music itself:

- YouTube Music only lets apps on its own list connect to its player (as Android Auto does). Google's Maps is on
  that list because of Google's signature, and a patched Maps loses that signature, so YouTube Music turns it away.
  This patch lets the patched Maps connect. Without it, Maps' card stays empty.
- With Morphe's **Third-party lyrics** also selected, it passes those lyrics and the line being sung on to Maps.

### Assistant autoplay

When the [BYD Destroyer Assistant](https://github.com/darkfakinaway69/BYD-Destroyer-Assistant) is asked to play
something, YouTube Music plays it in the background. Select it together with Morphe's
own YouTube Music patches. Tested with YouTube Music **9.35.54**.

| Option | Default | |
|---|---|---|
| Every request | off | Off: only the BYD Destroyer Assistant's requests play straight away. On: every app's do. |

## Patch log

> **For the developer only. Don't select it** unless the developer asks you for a log. It is temporary and will be
> removed later.

It adds a **Maps log**, **YT Music log** or **Files log** icon. Open it, tap **Recording**, reopen the app and do what
goes wrong, then open the icon again to **View**, **Save** or **Share** the log. Turn it off when done.

## License

GPLv3. See [LICENSE](LICENSE) and [NOTICE](NOTICE). Parts of the Google Maps patch are ported from
[fangkampanat/google-maps-automotive-patches](https://github.com/fangkampanat/google-maps-automotive-patches) (GPLv3).
Not affiliated with Morphe, Google or BYD.
