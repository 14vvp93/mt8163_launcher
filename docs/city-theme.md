# Місто / City — integration candidate

Separate branch based on existing theme/misto. The main branch and previous theme branch are unchanged.

- One shared 1280×720 coordinate system; dark/light static artwork.
- Speedometer: 0–220 km/h, 20 major / 5 minor, 250° sweep; RPM: 0–8000, redline 6500.
- GPS satellite count inside the speedometer; GPS replaces km/h only in GPS mode.
- Lighting indicators under digital speed; turn indicators under RPM.
- Exclusive central car and media states (existing swipe gesture). Existing live 3D model, not a baked car image.
- Media track and artist above spectrum; no hard rectangular border.
- Compact app sidebar, settings gear; existing system/auto/light/dark selection.
- Telemetry units V, km, °C; monochrome pictograms.

Artwork source is the previous Misto branch's static WebP, not the final conversational PNG mockup. Refined dial faces are generated as PNG at build time, not on the head unit. The latest exact mockups and all twelve final demo states still need asset transfer and review. No physical MT8163 regression test is claimed.
