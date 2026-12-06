# Google Maps (Automotive) voice engine

A patch for [Morphe](https://morphe.software) that makes **Google Maps Automotive** speak directions with the
text-to-speech app you choose, such as **SherpaTTS**, RHVoice or eSpeak NG, instead of requiring Google's TTS app.

It's made to be used **together with**
[fangkampanat/google-maps-automotive-patches](https://github.com/fangkampanat/google-maps-automotive-patches),
**in place of** their **Navigation speech** patch: turn Navigation speech **off** when you use this one.

## Why it's needed

Maps' device voice only works with Google's TTS app. Right after the voice engine starts, Maps checks which app
answered, and any other engine counts as failed and is never asked to speak. On a head unit without Google's TTS app
(most BYD units), the device voice stays silent. This patch makes Maps accept the engine you choose.

## Install

1. In Morphe Manager, add both patch sources:
   - `https://github.com/fangkampanat/google-maps-automotive-patches`
   - `https://github.com/darkfakinaway69/maps-voice-engine`
2. Patch Google Maps Automotive in **expert mode** with fangkampanat's patches, **except Navigation speech**, and
   **Navigation voice engine** from this source. Morphe Manager warns that patches come from several sources:
   continue.
3. Install, then open Maps' **Settings → Voice engine** to check or change the engine.

## Settings → Voice engine

A row in Maps' Settings, just before "About & help":

- **Choose the engine**: the system default (on units without one, the only or first installed engine), any installed
  TTS app, or Maps' default (Google's TTS app). Maps restarts to apply the choice.
- **Test voice**: speaks a sentence with the chosen engine and shows which engine answered.
- **Status**: the engine Maps' voice uses, its language, and how many prompts it made.

## Patch options

| Option | Default | |
|---|---|---|
| Voice engine | system | `system`, `maps`, or an engine's package name such as `org.woheller69.ttsengine` (SherpaTTS). Settings → Voice engine can change it. |

## How it works

- Every place Maps names Google's TTS app (`com.google.android.tts`) now gets the chosen engine's package, so Maps
  binds that engine and its start-up check accepts it.
- If the engine doesn't have Maps' exact language, Maps is given the closest one it has (or the engine's default
  voice), so Maps keeps using it.
- Maps chooses from its server settings whether directions come from Google's online voice, the device voice, or both.
  While another engine is chosen, the patch makes that choice "device voice only", so the chosen engine speaks every
  prompt. This part is ported from fangkampanat's Navigation speech patch (GPLv3).

## Limits

- **Turn off fangkampanat's Navigation speech patch.** Both change the same code in Maps, so with both selected one
  of them fails to patch. This patch takes over its job.
- The voice-choice part recognizes the Maps layouts that fangkampanat's patch knows (26.36 to 26.43, checked against
  26.10.120003.E). If Google changes that code, patching stops with "Unrecognized navigation TTS layout" until this
  patch is updated.

## Updating

Raise `version` in `gradle.properties` and push: GitHub builds and publishes the release, and Morphe Manager offers it.

## License

GPLv3. See [LICENSE](LICENSE) and [NOTICE](NOTICE). Not affiliated with Morphe, Google or BYD.
