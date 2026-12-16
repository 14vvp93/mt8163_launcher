# Місто / City — approved-artwork integration

Upload the exact conversation artifact `city_assets.zip` to the repository root on **theme/city-approved**. SHA-256: `5071813791bec2bb14adbd7f44b1d95d90f03cade3c50c800713c093573b4686`. The push workflow builds after the file is added. Gradle verifies the checksum and extracts it as Android resources; no fallback to legacy artwork.

The branch uses a shared 1280×720 coordinate system for home, apps and settings, preserving the car renderer, GPS, media session, spectrum, paging and mode preferences. Apps are installed applications, not baked example icons. The upper strip remains reserved. The reviewed static assets retain some differences from the generated concept images; visual/device tests remain required. The archive contains six static PNGs, tiles, two preview crops, a soft media scrim and a car-only platform ring.
