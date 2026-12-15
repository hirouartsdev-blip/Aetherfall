from pathlib import Path
import shutil
import subprocess
import zipfile
from build_fusion import ROOT, INSTANCE, libraries

classes = ROOT / "build/probe-classes"
classes.mkdir(exist_ok=True)
cp = ";".join(str(p) for p in libraries())
subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), *map(str, (ROOT / "probe").rglob("*.java"))], check=True)
server = ROOT / "test-server"
mods = server / "mods"; mods.mkdir(exist_ok=True)
old_test = mods / "aetherfall-unified-world-1.21.1-0.2.0.jar"
if old_test.exists():
    assert old_test.resolve().is_relative_to(ROOT.resolve())
    old_test.rename(old_test.with_suffix(".jar.disabled"))
with zipfile.ZipFile(mods / "fusion-probe.jar", "w", zipfile.ZIP_DEFLATED) as z:
    for file in classes.rglob("*.class"): z.write(file, file.relative_to(classes).as_posix())
    z.writestr("META-INF/neoforge.mods.toml", '''modLoader="javafml"
loaderVersion="[4,)"
license="Private test harness"
[[mixins]]
config="aetherfall-probe.mixins.json"
[[mods]]
modId="aetherfall_world_probe"
version="1.0.0"
displayName="Aetherfall World Validation"
[[dependencies.aetherfall_world_probe]]
modId="aetherfall_jjthunder"
type="required"
versionRange="*"
ordering="AFTER"
side="BOTH"
''')
    z.writestr("aetherfall-probe.mixins.json", '{"required":true,"minVersion":"0.8","package":"dev.aetherfall.probe.mixin","compatibilityLevel":"JAVA_21","mixins":["RegistryTestEntry"],"injectors":{"defaultRequire":1}}')
shutil.copy2(ROOT / "build/aetherfall-unified-world-1.21.1-0.2.1.jar", mods)
for pattern in ["GlitchCore*.jar", "TerraBlender*.jar", "lithostitched*.jar", "Quark*.jar", "Zeta*.jar"]:
    file = next((INSTANCE / "mods").glob(pattern)); shutil.copy2(file, mods / file.name)
# Only existing settings, never world saves or authentication/launcher data.
shutil.copytree(INSTANCE / "config", server / "config", dirs_exist_ok=True)
print("Prepared private modded registry test. No EULA accepted; no production world loaded.")
