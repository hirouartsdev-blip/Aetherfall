# Fire mouth attachment — first runtime evidence

Run completed at `2026-10-10T23:19:26Z` against the staged Ice & Fire candidate (SHA-256 prefix `9DB`). The harness reported PASS across four cases and the process exited normally, with all dimensions saved and Gradle BUILD SUCCESSFUL.

The controlled screenshots `bounded_cone`, `near_damage` and `wall_cover` were inspected. They show an open authored jaw and flames beginning at the visible mouth, expanding modestly along the stream. Original flame sprites remain individually visible; this is not a smooth volumetric mesh. The distant and wall-protected targets retained 1000 health, the nearby target changed from 1000 to 975.66675, and the physical endpoint remained within 24 blocks. The wall case clipped at 8.62 blocks. Captured particle origins matched the midpoint of the animated lip surfaces with zero measured error; the jaw reached 0.78697 radians.

The automatic hover case supplied functional server evidence: real flight approached to 20.53 blocks, breathing activated, hover reached 18 and target health changed to 986.6666. Its screenshot missed the moving dragon entirely, so it does **not** visually validate autonomous hover or its mouth attachment. Reusing one dragon also allowed short-lived particles from the previous wall case to be included in initial hover samples. The next harness filters samples until 35 case ticks have elapsed, follows the autonomous dragon with the observer only, and requires current particles plus a freshly rendered mouth/model inside the camera frustum before capture.

These files preserve the first run rather than replacing its missing-frame limitation with later results.
