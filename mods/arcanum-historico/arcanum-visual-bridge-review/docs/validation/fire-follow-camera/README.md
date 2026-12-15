# Fire follow-camera run — functional PASS, hover capture inconclusive

Completed `2026-10-10T23:34:05Z`, candidate SHA-256 `888E795DB2AC16259C60AA3A56A5E8798120E80B54E55817F4C5788FCD26E898`. The harness reported PASS and the game shut down normally (Gradle BUILD SUCCESSFUL).

The three controlled screenshots show mouth-anchored expanding flames. Packet/mechanics endpoints stayed within 24 blocks; distant and wall-protected targets retained health, while the near target changed from 1000 to 977.33344. Jaw opening measured 0.78697 radians and each particle birth origin matched the transformed lip midpoint. The 35-tick settling period removed previous-case particle contamination; the smaller female's lip gap now measured 0.683 blocks, compared with 1.451 for male age 90 and 2.561 for female age 125.

Autonomous hover approached to 19.006 blocks, opened its mouth, emitted new particles after settling, and damaged the real prey to 986.6666 health. It supplied 2972 anchored particle samples and a peak of 123 particles. The observer followed the dragon, and the screenshot includes the actual dragon and open jaw. However, no obvious flame stream is visible in that screenshot, so it still cannot certify the appearance of the jet during autonomous flight.

The capture condition counted particles in the engine without checking whether grown live flames themselves were in the camera frustum. The next harness requires at least 12 live, visible flames with sprite size at least 0.12, in addition to the fresh mouth/model checks. It records example positions, ages and sizes. This stricter capture condition is a diagnostic/test change only; no new production correction is inferred from this run.
