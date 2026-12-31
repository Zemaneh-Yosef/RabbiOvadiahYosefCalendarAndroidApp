# Calendar performance handoff

Branch `perf/calendar-rendering` starts at `c28d4ede`. Batch 1 covers only formatter and timezone reuse, obsolete calendar work, and custom backgrounds. No device timings or memory savings have been measured. Keep the selected-location date behavior, the 20/40-second display thresholds, and the Israel Motzaeh Shabbat exception. See [calculation invariants](app/CALCULATION-INVARIANTS.md) before changing any calculator cache.

Both debug modules compiled. The phone suite passed 255 tests with 3 skipped and no failures, including both new formatter tests. The following device checks are still outstanding.

## Verify Batch 1 on a device

Run `./gradlew :app:testDebugUnitTest :wearos:testDebugUnitTest` from the repository root. Wear OS compiles but has no unit tests. Both modules compile the formatter from `shared/src/main/java`. The phone's `ZmanTimeTest` exercises that code. Use `gradlew.bat` on Windows.

- Compare the daily list, weekly list, widget, and watch between New York and Jerusalem at the same instant. Toggle Hebrew and seconds. Check visible sunrise still displays seconds. A profiler should show no new geocoder per list row.
- Change dates rapidly as refraction data arrives, switch between weekly and daily, then rotate or leave the screen. Verify the final date, next-zeman arrow, and loading indicator. Queued work is skipped when superseded. An already running daily calculation can finish. Synchronous navigation paths still exist.
- Set a large custom background and resume several times. Check for one successful decode per unchanged file and screen size while the view survives. Replace the file, rotate, disable the background during loading, and try a missing file. Check that stale results never replace the new theme. The drawable belongs to the view and should be released on destruction.

## Batch 2 — battery and responsiveness

### 1. Countdown notification

Start in `notifications/NextZmanCountdownNotification.java` under the phone package. The current one-second handler rebuilds a notification, formats the title, and calls the foreground-service API on each tick. It also polls every second when no next time exists.

- Prototype a system countdown chronometer anchored at the next zeman. Keep the initial foreground-service promotion. Refresh the title, target and pending intent only when needed. Decide on a lower progress-bar update frequency and document any change to the visible countdown format.
- Update on target rollover, clock, location, settings and calculation changes. Back off when there is no event. Check dismissal, repeated starts, screen-off behavior and service restart.
- Measure notification posts and CPU time during identical 30-minute screen-off runs, including a rollover. Verify no extra alerts or stale targets.

### 2. Daily list updates

Inspect `activities/ui/zmanim/ZmanimFragment.java` and `classes/ZmanAdapter.java`. The current fast path preserves identical rows. Other changes replace the adapter or trigger a full rebind.

- Keep one adapter per view. Diff immutable row snapshots with stable identity, including non-zeman rows and duplicate labels. Use payloads for arrow movement and changes to a displayed time. Update precise timestamps even if the rounded labels match.
- Verify scroll position, expanded Misheyakir, click actions, appearance changes, Hebrew layout and accessibility focus. Count bound rows and slow frames on weather refresh and date navigation.

### 3. Terrain disk maintenance

Inspect `classes/netz/TerrainTiles.kt` and its callers in `NetzActivity.kt` and `HorizonViewActivity.kt`. Trim and prune guards are per instance. Preview and full renders construct separate instances.

- Coordinate maintenance by cache directory and terrain version, off the render path. Avoid simultaneous scans and protect versions still in use. Preserve disk limits, negative-cache expiration, offline reads and retry after failure.
- Count directory walks, file metadata calls and render latency on cold and warm caches. Run `TerrainTilesTest` and simulate concurrent renders with a version change.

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
