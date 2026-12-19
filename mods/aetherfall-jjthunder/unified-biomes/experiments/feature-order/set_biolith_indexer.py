"""Enable Biolith's documented fallback directly; dry-run unless --apply."""
import argparse
import datetime
import hashlib
import json
import os
import pathlib
import re
import tempfile

DEFAULT_PROFILE = pathlib.Path(r"C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall - JJThunder")

def sha(b):
    return hashlib.sha256(b).hexdigest()

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--profile", type=pathlib.Path, default=DEFAULT_PROFILE)
    parser.add_argument("--apply", action="store_true")
    args = parser.parse_args()
    profile = args.profile.resolve(strict=True)
    target = (profile / "defaultconfigs/biolith/general.json").resolve(strict=True)
    if not target.is_relative_to(profile):
        raise ValueError("Config target resolves outside the selected profile")
    original = target.read_bytes()
    data = json.loads(original.decode("utf-8-sig"))
    key = "force_resilient_feature_indexer"
    if type(data.get(key)) is not bool:
        raise ValueError("Expected existing boolean Biolith option")
    report = {"profile": str(profile), "config": str(target), "option": key,
              "before": data[key], "after": True, "applied": False,
              "restart_required": True, "before_sha256": sha(original)}
    if data[key]:
        report["status"] = "already_enabled"
        print(json.dumps(report, indent=2, ensure_ascii=False))
        return
    changed, count = re.subn(rb'("force_resilient_feature_indexer"\s*:\s*)false', rb'\g<1>true', original)
    if count != 1:
        raise ValueError("Expected exactly one serialized setting")
    desired = dict(data, **{key: True})
    if json.loads(changed.decode("utf-8-sig")) != desired:
        raise ValueError("Unexpected config change")
    report["after_sha256"] = sha(changed)
    if args.apply:
        stamp = datetime.datetime.now().astimezone().strftime("%Y%m%d-%H%M%S-%f")
        backup = profile / "performance-fix-backups" / ("biolith-" + stamp)
        backup.mkdir(parents=True, exist_ok=False)
        (backup / "general.json.before").write_bytes(original)
        # Compare again immediately before committing, preserving concurrent edits.
        if target.read_bytes() != original:
            raise RuntimeError("Config changed concurrently; no replacement applied")
        fd, temp_name = tempfile.mkstemp(prefix="general-biolith-", suffix=".tmp", dir=target.parent)
        try:
            with os.fdopen(fd, "wb") as output:
                output.write(changed)
            os.replace(temp_name, target)
        finally:
            if pathlib.Path(temp_name).exists():
                pathlib.Path(temp_name).unlink()
        if target.read_bytes() != changed:
            raise RuntimeError("Installed config did not match expected bytes")
        report.update(applied=True, status="enabled_for_next_process", backup=str(backup))
        (backup / "change.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    else:
        report["status"] = "dry_run"
    print(json.dumps(report, indent=2, ensure_ascii=False))

if __name__ == "__main__":
    main()
