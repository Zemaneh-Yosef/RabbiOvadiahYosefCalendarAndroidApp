# Calendar performance handoff

Branch `perf/calendar-rendering` starts at `c28d4ede`. Batch 1 covers only formatter and timezone reuse, obsolete calendar work, and custom backgrounds. Keep the selected-location date behavior, the 20/40-second display thresholds, and the Israel Motzaeh Shabbat exception. See [calculation invariants](app/CALCULATION-INVARIANTS.md) before changing any calculator cache.

After Batch 3 both debug modules compiled and the phone debug and instrumentation APKs assembled. The phone suite passed 264 unit tests with 3 skipped. Both new Android tests passed on a disposable emulator. The measurements below cover controlled workloads. Interactive device checks remain open.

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

## Batch 3 — implemented on top of `6d65a676`

### Panorama buffers

`Panorama` drops the source ARGB array as soon as Android successfully creates its immutable bitmap. It keeps the skyline and spans for projection and retinting. `NetzActivity` renders with the latest available air and replaces the displayed panorama when haze changes. A late retint cannot replace a newer render. Bitmaps are left to Android to reclaim when no longer displayed.

A temporary emulator probe kept three synthetic 1008 × 1280 panoramas alive and measured Java heap growth after garbage collection. Growth fell from 15,503,360 to 12,288 bytes. Bitmap allocations stayed at 15,482,880 bytes in both runs. This saves roughly 4.9 MiB per retained image at this size. The source and bitmap still overlap during conversion. `PanoramaBitmapTest` checks transparency, terrain color, reuse, retinting and continued access to the previous bitmap.

**Device check** — Measure peak Java and graphics memory while panning, scrubbing time, rotating and exiting. Check preview-to-full transitions, changing haze and alignment of the sun with the ridge. Compare frames against the parent commit.

### Atmospheric caches and decoded terrain

On `TRIM_MEMORY_BACKGROUND` or higher, the application releases decoded tiles, cached calculators, recent atmospheric media and the repository's strong references to recent data. Ordinary UI hiding keeps the caches warm. Active owners, weak lookups and offline files remain usable. Normal cache limits are unchanged. `MemoryTrimTest`, `TerrainTilesTest` and `HorizonMemoryTest` cover the callback threshold, repeated trimming, active results and offline reuse.

A temporary JVM probe replayed 14 days per city with recorded data for Jerusalem → Lakewood → London → Jerusalem. The baseline live heap dump included three calculators, six path media and one horizon set. The route ended with 252 result keys, no pending work and no listeners. Counting repeated lookups produced 84 hits in 84 requests on each warm pass. This measures immediate reuse of identical inputs.

In the changed build, used JVM heap after garbage collection fell from 24,810,720 to 15,505,184 bytes after explicit trimming (8.9 MiB). Reopening Jerusalem produced the same checksum. In that run the first calculation pass after trimming took 132 ms and its warm repeat took 1.6 ms. These are single desktop JVM observations. A return after eviction can incur recomputation. Profile navigation on a phone before tuning cache sizes.

## Reporting

Compare each batch to its parent on the same device, build type, location, weather data and screen size. Record cold and warm runs separately. Include median and p95 frame time, peak and retained memory, and workload-specific counters. Keep each follow-up independently reversible.
