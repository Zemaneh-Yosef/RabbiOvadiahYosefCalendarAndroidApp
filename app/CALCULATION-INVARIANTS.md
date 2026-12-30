# Calculation invariants

The calculations follow the ROYZmanim website (`Zemaneh-Yosef/royzmanimwebsite`), pinned at commit `3ce9686`. The iOS app keeps the
same rules in its own `Packages/ROYZmanimKit/CALCULATION-INVARIANTS.md`: change both together. The website's reasons and measurements
are in its `_tests/refraction/ray-invariants.md` and `load-invariants.md`.

## Degree-based times

* The degree-based dawn and nightfall count from 17 March of the shown date's own (civil) year.
* That day is worked out in the place's monthly average air, or in standard air where there are no averages. Its own weather, once a
  forecast reaches it, must not move the rest of the year. The other times of 17 March itself keep that day's weather.
* The watch gets the finished ratios from the phone (`WatchZmanimSync`, "equinox").
* Haze never moves a degree-based tzet past solar midnight.

## Rays

* Once the air no longer changes along the way (past the last column of the forecast, and past the nearer surface where there is one),
  a ray that turns down can never rise above that height again. It leads to no true altitude and is not followed further. One that
  turns down before that may still leave, and is followed.
* Where the air bends light more than the Earth curves above a forecast level and less below it, a level ray at that level is carried
  along it for as long as that holds, not stepped back and forth across it.
* A ray that leads nowhere is an answer (NaN). It is worked out once, and never becomes a time or a zero.
* Running out of steps is not an answer: it is a failure (below), and the visible time fails as a whole, since the vantage point left
  out could be the first. The listed sunrise uses the standard horizon, as for any weather it can't use.
* A ray's last stretch, above the forecast, is looked up only between rays that all climb at less than straight up.
* Every ridge is searched for on its own, so its height doesn't depend on which ridge was asked about before it.
* Leaving out vantage points that can't be first changes no time. The whole Sun is up only once the lowest point of its edge is clear;
  for any other part it is the top of the disk that must stay below. The 15 s rule's most in the place's longest night is allowed for.

## The visible sunrise in a forecast's air (the three-second rule)

* It applies to the first and the whole Sun, in a forecast's air along the path. Sunset, the listed and sea-level times, average air,
  one-temperature air and standard air keep their rules.
* The earliest time in the whole place is found first in each version of the air, and only those times are weighted.
* The forecast's sharp corners in temperature are rounded over land, and its levels are taken out one by one, the sharpest bend first.
  A version counts by 9 / (9 + d^2) of what is left, d being the seconds between its sharp and its rounded time. A version whose
  horizon ray is held passes its share on. Water columns are kept as they are.
* An eye more than 3 m above its ground also gets the same with the levels up to its height kept, mixed in by the website's fixed
  curve. For an eye looking down, the height is that of the ray's lowest point.
* Where no version gives a time, the place's average air does: its monthly averages, or standard air without them, with the gradual
  15 s rule.
* A Sun not seen for another reason (it doesn't rise, or rises outside the horizon's data) stays not seen.
* The horizon view keeps showing the forecast itself.

## Failures

* A failure is not an answer. A visible sunrise whose calculation failed is tried once more. Failing again, the fallback is shown
  for now and nothing is stored, so a later launch tries again. "Not seen to rise" is an answer, and is stored.

## Ground heights

* A pixel of a height tile counts only if it is opaque, isn't the empty value (R, G and B all 0, -32768 m) and lies within the
  guard's limits for ground. Land below sea level is kept.
* A tile of the server's whose pixel doesn't count is replaced by AWS's for that height. If AWS's doesn't either, there is no height.
* AWS's sea bed is laid at 0, after the pixel is checked.

## The forecast's air (air version 5)

* The air is numbered (`AIR_VERSION`, 5). An answer of the server's, a stored forecast or a stored sunrise of another version is never
  used. Raise the number together with the website's.
* The forecast is asked for from yesterday's sunrise to this Saturday, and from Wednesday on to the next Saturday. Later days use
  average air. The days are counted by the Sun at the place, not by the phone's clock. Yesterday comes with every new forecast.
* The air 2 m above the ground is given its pressure at that height, and forecast levels at or below it are left out. The forecast's
  heights are turned into metres before a ray is traced through them.
* From 10 to 150 km away the air is blended between the four cells of the weather model around a point. Nearer, and from 200 km on,
  the nearest cell is taken.
* The direction and the hour of an event are those of the Sun's centre at -0.833 degrees.
* Water and land are told apart by the ground height of the cell, a lake by its own height. The sunset correction for land applies by
  the share of land.
* A model that has ended, or gives holes, is replaced by the next as a whole. Air no atmosphere can have is refused.

## Where the air comes from

* Our server's ready-made air comes first (`/v1/air`). It counts only if its version is this one and it reaches the last forecast day.
  Otherwise the app works out the same air itself, from our copy of the forecasts, or from Open-Meteo's own service.
* Our copy counts only while its status says that it was checked within the hour, and that it isn't behind on the models asked for.
  After a failure it is left alone for five minutes. A refusal (4xx) is an answer, not a failure.
* Humidity isn't in our copy: with that setting on, the forecast comes from Open-Meteo.
* While our server is up, a limit reached at Open-Meteo doesn't stop a forecast.
* Every request names the app. Our server refuses others.

## Netz's own air

* The visible sunrise is seen through the air of the vantage point that sees the Sun first. That point is found in standard air, for
  each date. Everything else (the listed times, dawn, nightfall) keeps the air of the person's own place.
* It is tied to the horizon it was worked out from (its area, terrain and points). For another horizon it isn't used.
* Where it is missing, the place's own air is used, never none.
* A partial answer is completed from the stored one and doesn't replace it.
* The visible sunset can have the same. It is off (`VISIBLE_SUNSET_AIR`): nothing is worked out, downloaded for it or stored. Neither
  app shows a visible sunset.

## Terrain

* A place's first visit downloads only the directions the Sun passes on the forecast's days, and shows the times with them. The whole
  horizon follows at once, and only it is stored. Both give the same times.
* On a date outside the part's days there is no visible time yet, as opposed to a Sun that isn't seen. Nothing is stored for it.
* The lowest ground and floor of the whole horizon come with the part, so that its rays may go as low as with the whole.
* A vantage point has a profile only for the event it is kept for. An empty profile isn't a flat horizon: the point is left out.
* The horizon comes without base levels where the person's own base level is used. That one counts only if its settings are the
  horizon's. If it can't be had, the horizon is asked for with base levels.
* A horizon the server calls outdated is used, and checked again soon. A changed boundary of the area counts as changed terrain.

## Which place's data are used

* A new position counts only when the phone's own accuracy shows that it moved: it is further from the last one than the 95% radius of the
  two fixes together. A rough fix never replaces a precise one that it agrees with.
* Each kind of data is used until its own boundary is crossed, not all at once at some distance:

| Data | Used until | Measured (30 December 2026) |
|---|---|---|
| Horizon | the end of the area's outline | the server sends the outline |
| Haze | the end of the CAMS cell: 0.4 degrees, edges at 40.6, 41.0, ... | the values change exactly there, in 6 regions; Open-Meteo reports 0.1 degree centres inside it |
| Monthly averages | the end of the cell of ECMWF's O1280 grid (about 9 km) | all of 40 centres reported are the grid's |
| Light pollution | the end of the atlas's pixel (30 arc-seconds) | as the server reads it |
| Forecast | 250 m from where it was asked for | below |

* The forecast has no edge: it is blended along the path, and the times don't jump where a model's cell ends. They drift. 44 places, two
  directions, five days, the sea-level and the elevated sunrise and sunset, a forecast used at a distance against the place's own:

| Distance | Middle | 95 in 100 within | Most |
|---|---|---|---|
| 100 m | 0.1 s | 0.9 s | 1.5 s |
| 250 m | 0.1-0.2 s | 1.1-1.4 s | 3.4 s |
| 500 m | 0.3 s | 1.7-2.3 s | 4.6 s |
| 1 km | 0.6 s | 3.9-4.4 s | 9.5 s |

* Data whose source reported no cell, or for the averages one that is not the grid's, serve only the place they were asked for.
* What several places share (a horizon, a forecast's air, the years of haze) is in memory once.

## What is stored of a forecast

* An incomplete forecast, or a one-temperature one, is usable offline but never counts as current. The next ordinary load tries again,
  unless Open-Meteo has said to wait.
* A complete stored forecast is never replaced by a worse one: what the new one lacks is taken from it.
* A forecast that doesn't reach the last forecast day is out of date, however new its run.

## Undoing a change

Revert its commits. Stored visible sunrises carry the app's build in their fingerprint (`RefractionSupport`), so they are worked out
again once after any update. No stored file needs to be converted or deleted.

Forecasts are stored under names that carry the air's version, and horizons with the version of their layout. An older app doesn't find
them and downloads its own. Loading twice gives the same files as loading once.
