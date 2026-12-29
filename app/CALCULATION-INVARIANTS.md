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
