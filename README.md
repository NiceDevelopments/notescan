# NoteScan – Sheet Music Scanner for Android

Take a photo of printed sheet music and hear it played.

**[Get NoteScan on Google Play](https://play.google.com/store/apps/details?id=com.nicedevelopments.vomblatt)** · [Website and guide](https://nicedevelopments.github.io/notescan-guide/) · [Deutsche Website](https://nicedevelopments.github.io/notescan-guide/de/)

![NoteScan: scan sheet music and hear it played](store/out/en-US/feature.png)

The notes are recognized on the phone itself. Your sheet music is not uploaded, and you don't need an account.

## What it does

- Reads piano music, piano music with a vocal line, and songbook pages with just the melody
- Shows the piece as a clean score or on your original photo, with a line that follows the music
- Lets you correct misread notes and keeps the pencil markings from your paper copy
- Available in 21 languages, for Android 8.0 and later

It works best with a clear photo of a printed page. Handwritten music is not recognized.

## Free and Pro

**Free, without ads:** scan one page at a time, listen, correct notes, keep a library, open MusicXML files, back up your pieces.

**NoteScan Pro (one-time purchase, no subscription):** several pages and PDF files, mute one hand, loop bars, change the tempo, metronome, transpose, export as PDF, MusicXML or MIDI. New in 0.1.9: chord sheets with lyrics, guitar and bass sounds, and an accompaniment that plays the chords printed on the page.

## Building

Requirements: Android Studio (JDK 17+), Android SDK 36, Python 3.10 for the Chaquopy build
(set `CHAQUOPY_PYTHON` to its path if `python3.10` is not on the `PATH`).

```bash
./gradlew assembleDebug testDebugUnitTest
```

The recognition models (`models/src/main/assets/models`, ONNX) come from
[homr](https://github.com/liebharc/homr); `decoderstep_*.onnx` is derived from homr's decoder with
`tools/make_decoder_step.py`.

## Structure

| Path | Content |
|---|---|
| `app/src/main/java/.../model` | Score model, MusicXML reader, playback order (repeats, ties, dynamics), corrections |
| `app/src/main/java/.../engrave` | Own music engraving with the Bravura font, layout following the photo |
| `app/src/main/java/.../audio` | Sampler and sequencer (piano, guitar and bass samples) |
| `app/src/main/java/.../recognize` | homr via Chaquopy (Python 3.10) and ONNX Runtime, text recognition with ML Kit |
| `app/src/main/python` | homr (unchanged) and `vomblatt_omr.py`: entry point and post-processing (pedal, hairpins, fingerings, pencil notes …) |
| `store/` | Play Store graphics (HTML rendered with headless Chrome) and the public-domain sample sheets used for them |

## License

NoteScan is free software under the **GNU Affero General Public License v3.0** (see `LICENSE`),
because it includes [homr](https://github.com/liebharc/homr) (AGPL-3.0).

Third-party components:

- homr – Christian Liebhardt and contributors, AGPL-3.0; segmentation based on oemer (MIT)
- Salamander Grand Piano V3 – Alexander Holm, CC BY 3.0
- Guitar and bass sounds – Meta-open-sound by Meta, CC0 1.0
- Bravura – Steinberg Media Technologies, SIL Open Font License 1.1
- Instrument Sans – Rodrigo Fuenzalida and Jordan Egstad, SIL Open Font License 1.1
- ONNX Runtime (MIT), Chaquopy, Google ML Kit text recognition and Google Play Billing under their own terms

The license texts are in `app/src/main/assets/licenses`. The name “NoteScan” and the logo are not
covered by the AGPL license.
