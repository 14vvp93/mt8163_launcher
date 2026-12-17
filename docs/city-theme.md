# Місто / City — approved-artwork integration

The exact reviewed archive `city_assets.zip` is committed losslessly as 18 numbered binary parts in `app/src/main/cityAssetsParts`. Gradle reconstructs the archive, verifies SHA-256 `5071813791bec2bb14adbd7f44b1d95d90f03cade3c50c800713c093573b4686`, and extracts the static Android resources. No manual upload or fallback to legacy artwork is required.

The branch uses a shared 1280×720 coordinate system for home, apps and settings, preserving the car renderer, GPS, media session, spectrum, paging and mode preferences. Apps are installed applications, not baked example icons. The upper strip remains reserved. The reviewed static assets retain some differences from the generated concept images; visual/device tests remain required. The archive contains six static PNGs, tiles, two preview crops, a soft media scrim and a car-only platform ring.
