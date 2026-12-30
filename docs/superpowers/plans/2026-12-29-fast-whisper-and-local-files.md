# Faster Whisper on newer phones, and local files

Date: 2026-12-29
Branch: `feature/fast-whisper-local-files` (off `main` @ `a62c3c6749`)

## Owner decisions (2026-12-29)

- Bring the Files feature back, local only: add, open, edit, play and delete audio
  or video files on the phone. No upload, no cloud status, no storage quota.
- Build a faster Whisper library. The owner's phone is a Pixel 9 Pro.

## Task 1: faster Whisper on ARMv8.2 phones

The committed library targets plain ARMv8.0, so ggml falls back to slow paths for
the half-precision (f16) model. Ship a second arm64 library built with
`armv8.2-a+fp16+dotprod` and pick it at load time from the CPU features the kernel
reports. The baseline library stays, so older phones keep working instead of
crashing on an unknown instruction. Cost: about 3 MB in the APK.

## Task 2: local files

Restore the pre-Stage-A code (`2585c8a61d`, `modules/features/profile/.../cloud`)
without its cloud parts:

- Files list in the Profile tab, with sort, multi-select, swipe actions and an add button.
- Add/edit screen (name, colour, custom image), also reachable by sharing or opening
  an audio or video file from another app.
- Bottom sheet for a file: play, Up Next, played, bookmarks, edit, delete. Also used
  when a file is tapped in Up Next or the player.
- Two settings: add new files to Up Next, delete a file after playing.

Not included: transcription of local files (the worker only handles podcast episodes).
