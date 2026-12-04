# HIHUUU — Sound Sticker Studio

HIHUUU is an Android sticker creator built with Kotlin and Jetpack Compose. It lets users import or capture an image, record/import audio, edit the sticker artwork, apply voice filters, save sticker packs, and render an audio-reactive MP4.

## WhatsApp sound-sticker workflow

WhatsApp's native sound-sticker feature is being rolled out gradually. On accounts where **Create sticker** and **Add sound** are available, the intended workflow is:

1. Create a sticker in HIHUUU and attach/record its sound.
2. Render the audio-reactive MP4 from the sticker pack.
3. HIHUUU saves the MP4 to **Gallery → Movies → HIHUUU**.
4. In WhatsApp, open the sticker picker and choose **Create sticker**.
5. Select the HIHUUU MP4. In WhatsApp's editor, review the animation and audio track, then save/send the sound sticker.

The WhatsApp editor is the final authoring step. Availability depends on the WhatsApp version and account rollout.

## Important platform limitation

The public third-party WhatsApp sticker-pack ContentProvider contract supports sticker image assets (WebP) and pack metadata. It does **not** currently expose a public audio attachment field for third-party sticker packs. The official WhatsApp stickers repository stated on 24 November 2026 that a third-party sound-sticker API is not available yet, though it is on their roadmap.

Therefore:
- **Add to WhatsApp** for ordinary WebP sticker packs does not attach audio.
- Sharing an audio file sends a separate audio/voice message.
- Sharing an MP4 directly sends a video.
- The supported path in this version is to save the MP4 to Gallery and let WhatsApp's own **Create sticker** editor create the native sound sticker when the feature is enabled.

HIHUUU does not log in to, automate, or impersonate a WhatsApp account.

## Main capabilities

- Image import and camera capture
- Background removal, crop/outline/caption editing
- Microphone recording and audio import
- Audio trimming, waveform preview, voice effects
- Local Room database for sticker packs
- WebP sticker export and standard WhatsApp pack provider
- Audio-reactive MP4 rendering
- Save rendered MP4 to the public Gallery folder for WhatsApp's Create sticker flow

## Build

Open the project in Android Studio and build the `app` module. The project uses Gradle Kotlin DSL and a Gradle wrapper. A successful source update is not the same as a verified APK build; test on a real Android device and record the WhatsApp version/account used for sound-sticker verification.

## Verification checklist

- [ ] Build debug APK successfully
- [ ] Test microphone permission and recording
- [ ] Test audio import and playback
- [ ] Confirm exported MP4 contains both video and audible AAC audio
- [ ] Confirm MP4 appears in Gallery → Movies → HIHUUU
- [ ] On a WhatsApp account with Sound Sticker enabled, create a sticker from the exported MP4
- [ ] Send it to a second device and confirm tapping the audio icon plays the sound
