#!/usr/bin/env bash
# The data layer reads the time, and waits, only through DataEnvironment (now, today(), sleep), so tests can replay
# recorded responses at a fixed instant. This fails on any other read of the device clock in it. A line that must read
# it anyway (DataEnvironment's own defaults) carries a "clock-read-ok" comment.
set -euo pipefail
cd "$(dirname "$0")/../.."
dirs=(app/src/main/java/com/ej/rovadiahyosefcalendar/classes/royzmanim app/src/main/java/com/ej/rovadiahyosefcalendar/classes/netz)
pattern='System(\.|::)currentTimeMillis|System(\.|::)nanoTime|SystemClock\.|\b(Instant|LocalDate|LocalDateTime|LocalTime|ZonedDateTime|OffsetDateTime|Year|YearMonth)\.now\(|Clock\.system|(^|[^A-Za-z_.])Date\(\)|Calendar\.getInstance\(|Thread\.sleep\('
if hits=$(grep -rnE "$pattern" "${dirs[@]}" | grep -v 'clock-read-ok'); then
  echo "Direct clock reads in the data layer; use DataEnvironment.now()/today()/sleep instead:" >&2
  echo "$hits" >&2
  exit 1
fi
echo "No direct clock reads in the data layer."
