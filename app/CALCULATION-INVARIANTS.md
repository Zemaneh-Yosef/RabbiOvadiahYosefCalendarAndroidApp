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

## Undoing a change

Revert its commits. Stored visible sunrises carry the app's build in their fingerprint (`RefractionSupport`), so they are worked out
again once after any update. No stored file needs to be converted or deleted.
