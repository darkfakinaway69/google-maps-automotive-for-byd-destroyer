# Maps voice engine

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
3. Install, then open the **Maps voice** tile in the app list (it has Maps' icon) to check or change the engine.

## The "Maps voice" tile

- **Choose the engine**: the system default (on units without one, the only or first installed engine), any installed
  TTS app, or Maps' default (Google's TTS app). Maps closes to apply the choice.
- **Test voice**: speaks a sentence with the chosen engine and shows which engine answered.
- **Status**: the engine Maps' voice uses, its language, and how many prompts it made.

## Patch options

| Option | Default | |
|---|---|---|
| Voice engine | system | `system`, `maps`, or an engine's package name such as `org.woheller69.ttsengine` (SherpaTTS). The tile can change it. |

## How it works

- Every place Maps names Google's TTS app (`com.google.android.tts`) now gets the chosen engine's package, so Maps
  binds that engine and its start-up check accepts it.
- If the engine doesn't have Maps' exact language, Maps is given the closest one it has (or the engine's default
  voice), so Maps keeps using it.

## Limits

- **Don't combine it with fangkampanat's Navigation speech patch.** That patch has Maps prepare Google's online
  voice next to the device voice; with both patches, directions don't come from the chosen engine reliably. Tested
  on a BYD head unit: with Navigation speech off, the chosen engine (SherpaTTS) speaks the directions.
- Maps still decides when to use its device voice from its own settings.
- Tested with Google Maps Automotive 26.10.120003.E.

## Updating

Raise `version` in `gradle.properties` and push: GitHub builds and publishes the release, and Morphe Manager offers it.

## License

GPLv3. See [LICENSE](LICENSE) and [NOTICE](NOTICE). Not affiliated with Morphe, Google or BYD.
