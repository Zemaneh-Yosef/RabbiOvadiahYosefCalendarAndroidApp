# Calendar performance handoff

Branch `perf/calendar-rendering` starts at `c28d4ede`. Batch 1 covers only formatter and timezone reuse, obsolete calendar work, and custom backgrounds. No device timings or memory savings have been measured. Keep the selected-location date behavior, the 20/40-second display thresholds, and the Israel Motzaeh Shabbat exception. See [calculation invariants](app/CALCULATION-INVARIANTS.md) before changing any calculator cache.

After Batch 2 both debug modules compiled and the phone debug APK assembled. The phone suite passed 262 tests, with 3 skipped and no failures. D8 emitted Kotlin metadata rewriting warnings during packaging. No device or emulator was connected. Batch 3 remains open.

## Verify Batch 1 on a device

Run `./gradlew :app:testDebugUnitTest :wearos:testDebugUnitTest` from the repository root. Wear OS compiles but has no unit tests. Both modules compile the formatter from `shared/src/main/java`. The phone's `ZmanTimeTest` exercises that code. Use `gradlew.bat` on Windows.

- Compare the daily list, weekly list, widget, and watch between New York and Jerusalem at the same instant. Toggle Hebrew and seconds. Check visible sunrise still displays seconds. A profiler should show no new geocoder per list row.
- Change dates rapidly as refraction data arrives, switch between weekly and daily, then rotate or leave the screen. Verify the final date, next-zeman arrow, and loading indicator. Queued work is skipped when superseded. An already running daily calculation can finish. Synchronous navigation paths still exist.
- Set a large custom background and resume several times. Check for one successful decode per unchanged file and screen size while the view survives. Replace the file, rotate, disable the background during loading, and try a missing file. Check that stale results never replace the new theme. The drawable belongs to the view and should be released on destruction.

## Batch 2 — implemented on top of `fb5e9890`

### Countdown notification

`NextZmanCountdownNotification` now uses Android's countdown chronometer. The system controls the presentation of seconds instead of the old fixed hours/minutes/seconds text. The app refreshes the progress bar at most once a minute during steady operation, with additional updates for rollover, screen wake, clock, settings, location or calculation changes. The service promotes itself at startup and reuses its pending intent. Next-zeman calculation runs on a serial worker. Missing events retry after a minute. `CountdownTimingTest` checks scheduling and progress bounds.

**Device check** — Compare 30-minute screen-off runs against `fb5e9890`. Record notification posts and CPU time. Cross a rollover, wake the screen, switch places, change the clock, disable the feature and restart. Confirm the new timer is legible, the target is current, and updates remain silent. Handler wakeups can be delayed during deep sleep.

### Daily list

`ZmanAdapter` keeps immutable row snapshots for DiffUtil, updates the live entries even when displayed times match, and uses partial binds for times and arrows. The daily and information lists retain their adapters. The expanded Misheyakir row stays expanded for same-day refreshes. `ZmanRowTest` covers duplicate labels, changing instants, arrows and a fast-day subtitle.

**Device check** — Count row binds and dropped frames during a weather refresh and a change of date. Check scroll position, focus and click targets, especially on a fast day, in Hebrew, after expanding Misheyakir, and after changing custom colors.

### Terrain disk maintenance

`TileMaintenance` shares the 150 MiB disk budget by cache root. Maintenance runs on a serial worker, defers cleanup during active terrain requests, skips temporary files and estimates when another scan is needed based on bytes written. It retires old version directories before deleting them. The cache remains best effort. `TileMaintenanceTest` covers overlapping users, coalescing, pruning retries and temporary files.

**Device check** — Compare disk walks and frame times for preview and full renders with cold and warm caches, simultaneous requests, a terrain version change and offline reuse. Check that cache usage returns below the cap after the worker drains.

## Batch 3 — memory

### 4. Panorama buffers

In `classes/netz/HorizonPanorama.kt`, a panorama retains an ARGB pixel array and a lazy bitmap. Each buffer costs roughly width × height × 4 bytes. Inspect preview, full render and retint lifetimes together.

- Separate the production bitmap owner from raw pixel access used in `NetzTest`. Release redundant storage once the bitmap is ready. Preserve spans for retinting and skyline data for projection. Never recycle a bitmap still being displayed.
- Compare peak Java and native graphics memory while panning, dragging the time slider, rotating and exiting. Verify transparent sky, horizon alignment and pixel parity for full and retinted renders.

### 5. Atmospheric caches and memory pressure

Profile `RefractionSupport.kt`, `RefractionRepository.kt`, `Atmosphere.kt` and `ROYSPACalculator.kt` under `classes/royzmanim`. Existing caches use bounds and weak references. Measure retained bytes, hit rates and recomputation time before changing limits.

- Repeat a fixed route across several saved cities and weeks. Capture a heap dump after returning to the first city. Check retained media, horizons, calculator keys, pending work and listener lifetimes.
- If justified, release rebuildable caches on memory pressure. Protect active computations and persisted offline data. Re-run horizon memory, atmospheric parity and sunrise tests and measure warm navigation after eviction.

## Reporting

Compare each batch to its parent on the same device, build type, location, weather data and screen size. Record cold and warm runs separately. Include median and p95 frame time, peak and retained memory, and workload-specific counters. Keep each follow-up independently reversible.
