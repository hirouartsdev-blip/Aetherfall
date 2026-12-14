# Visual smoke evidence — Arcanum Visual Bridge 0.3.1

Executed in a real Minecraft 1.21.1 client with NeoForge 21.1.257 in a newly created `runs/visual-smoke` world. `build` and `runCrushVisualSmoke` both passed.

The smoke submits synthetic client visual phases for Crush (MARK/FALL/IMPACT) and a synthetic WIND|FIRE tornado field. It verifies that the client renderer draws the reused Iron’s Spectral Hammer model above its target mark, records an impact presentation, and leaves the fixture’s HP unchanged. It also verifies that the client renders the wind/fire particle field and that its fire style remains active.

This smoke does **not** cast an Ars spell or validate gameplay damage, mana cost, or an actual spell recipe. The screenshots are real framebuffer captures from Minecraft; spell state is synthetic.

See `crush-visual-smoke-report.json` for exact counters and the test scope.
