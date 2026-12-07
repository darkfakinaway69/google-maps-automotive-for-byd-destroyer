# BYD app Morphe patches

[Morphe](https://morphe.software) patches for apps on **BYD head units** (DiLink), made for cars without Google
services.

## Patches

| App | Patch | What it does |
|---|---|---|
| Google Maps Automotive | [Navigation voice engine](#google-maps-automotive) | Speaks directions with the text-to-speech app you choose, such as SherpaTTS, instead of requiring Google's TTS app. |
| YouTube Music | [Assistant autoplay](#youtube-music) | Plays the top result when the BYD Destroyer Assistant asks for a song, instead of only showing the search results. |

## Install

1. In Morphe Manager, add this patch source:
   `https://github.com/darkfakinaway69/byd-app-morphe-patches`
2. Add the other sources an app's section below asks for, and patch that app with the listed patches.

Morphe Manager can patch an app with patches from several sources in **expert mode**. It warns that the patches come
from several sources: continue.

---

## Google Maps Automotive

### Navigation voice engine

Makes Google Maps Automotive speak directions with the text-to-speech app you choose, such as **SherpaTTS**, RHVoice
or eSpeak NG, instead of requiring Google's TTS app.

Use it **together with**
[fangkampanat/google-maps-automotive-patches](https://github.com/fangkampanat/google-maps-automotive-patches),
**in place of** their **Navigation speech** patch.

**Install**

1. Add both sources in Morphe Manager: this one and
   `https://github.com/fangkampanat/google-maps-automotive-patches`.
2. In expert mode, select fangkampanat's patches **except Navigation speech**, and **Navigation voice engine** from
   this source.
3. Install, then open Maps' **Settings → Voice engine** to check or change the engine.

**Why it's needed**

Maps' device voice only works with Google's TTS app. Right after the voice engine starts, Maps checks which app
answered; any other engine counts as failed and is never asked to speak. On a head unit without Google's TTS app
(most BYD units), the device voice stays silent. This patch makes Maps accept the engine you choose.

**Settings → Voice engine**

A row in Maps' Settings, just before "About & help":

- **Choose the engine**: the system default (on units without one, the only or first installed engine), any installed
  TTS app, or Maps' default (Google's TTS app). Maps restarts to apply the choice.
- **Test voice**: speaks a sentence with the chosen engine and shows which engine answered.
- **Status**: the engine Maps' voice uses, its language, Maps' voice choice, and how many prompts it made.

**Patch option**

| Option | Default | |
|---|---|---|
| Voice engine | system | `system`, `maps`, or an engine's package name such as `org.woheller69.ttsengine` (SherpaTTS). Settings → Voice engine can change it. |

**How it works**

- Every place Maps names Google's TTS app (`com.google.android.tts`) now gets the chosen engine's package, so Maps
  binds that engine and its start-up check accepts it.
- If the engine doesn't have Maps' exact language, Maps is given the closest one it has (or the engine's default
  voice), so Maps keeps using it.
- Maps chooses from its server settings whether directions come from Google's online voice, the device voice, or both.
  While another engine is chosen, the patch makes that choice "device voice only", so the chosen engine speaks every
  prompt. This part is ported from fangkampanat's Navigation speech patch (GPLv3).

**Limits**

- **Turn off fangkampanat's Navigation speech patch.** Both change the same code in Maps, so with both selected one
  of them fails to patch. This patch takes over its job.
- The voice-choice part recognizes the Maps layouts that fangkampanat's patch knows (26.36 to 26.43, checked against
  26.10.120003.E). If Google changes that code, patching stops with "Unrecognized navigation TTS layout" until this
  patch is updated.

## YouTube Music

### Assistant autoplay

When the [BYD Destroyer Assistant](https://github.com/darkfakinaway69/BYD-Destroyer-Assistant) is asked to play
something, YouTube Music starts the top result instead of only showing the search results.

Use it **together with** Morphe's own YouTube Music patches (the default Morphe source).

**Install**

1. Morphe's source is already in Morphe Manager; add this one too.
2. In expert mode, select Morphe's YouTube Music patches as usual, and **Assistant autoplay** from this source.
   Tested against YouTube Music **9.35.54**.

**Why it's needed**

Apps ask a music app to play something with a "play from search" request. YouTube Music only plays the song itself
for Google's own apps (Google Assistant, Android Auto); for every other app it opens the search, and you tap play.

**Patch option**

| Option | Default | |
|---|---|---|
| Every request | off | Off: only requests from the BYD Destroyer Assistant (its `AUTOPLAY` extra) play straight away. On: every app's "play from search" request does. |

**How it works**

- YouTube Music's own player takes "play from search" from apps on its allowlist, and YouTube Music itself is always
  on it. So when the request asks for autoplay, the patch passes the search to YouTube Music's player from inside the
  app, and skips the search page.
- If the player can't be reached, YouTube Music opens the search as before.
- If the request also has the assistant's `BACKGROUND` extra, YouTube Music moves its screen to the back as soon as
  the song plays: the music keeps going behind whatever was open before.

**Limits**

- YouTube Music still opens for about a second before it steps aside: a patch can't start the song with no screen at all.
- The very first request after YouTube Music starts may stay on screen (the patch hasn't seen its screen yet). The
  assistant then presses Back itself, so the music still ends up in the background.
- Needs BYD Destroyer Assistant from after this update: it checks whether YouTube Music has this patch and then sends
  the "play from search" request with `AUTOPLAY` and `BACKGROUND`.

---

## Updating

Raise `version` in `gradle.properties` and push: GitHub builds and publishes the release, and Morphe Manager offers
the update.

## License

GPLv3. See [LICENSE](LICENSE) and [NOTICE](NOTICE). Parts of the Google Maps patch are ported from
[fangkampanat/google-maps-automotive-patches](https://github.com/fangkampanat/google-maps-automotive-patches) (GPLv3).
Not affiliated with Morphe, Google or BYD.
