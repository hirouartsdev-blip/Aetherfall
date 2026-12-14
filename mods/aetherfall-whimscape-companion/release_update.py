"""Manifest-driven, reversible companion update. Build/plan never modify the profile.

Only the install subcommand mutates the named profile. Runtime is never claimed.
Rollback restores the old pack and only this pack's resourcePacks selection entry.
"""
from pathlib import Path, PurePosixPath
import argparse
import datetime
import hashlib
import io
import json
import os
import re
import shutil
import subprocess
import uuid
import zipfile

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent
PROFILE = Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
SELECTION = re.compile(rb'(?m)^resourcePacks:(\[[^\r\n]*\])')
PREFIX = 'Aetherfall-Whimscape-Companion-'
CONFIRMED_OTHER_JAVA = set()


def require(condition, message):
    if not condition:
        raise ValueError(message)


def sha(data):
    return hashlib.sha256(data).hexdigest()


def file_sha(path):
    return sha(Path(path).read_bytes())


def strict_json(data):
    def pairs(items):
        result = {}
        for key, value in items:
            require(key not in result, f'Duplicate JSON key: {key}')
            result[key] = value
        return result
    return json.loads(data, object_pairs_hook=pairs,
                      parse_constant=lambda value: (_ for _ in ()).throw(ValueError(f'Invalid JSON number: {value}')))


def json_bytes(data):
    return (json.dumps(data, ensure_ascii=False, indent=2, allow_nan=False) + '\n').encode('utf-8')


def project_file(value):
    path = (ROOT / value).resolve()
    require(path.is_relative_to(ROOT), 'A source path escapes this project.')
    require(path.is_file(), f'Missing project file: {path}')
    return path


def validate_png(data, size, require_rgba=True):
    require(data.startswith(b'\x89PNG\r\n\x1a\n'), 'Asset is not a PNG.')
    with Image.open(io.BytesIO(data)) as image:
        require(image.format == 'PNG', 'Texture must be a PNG.')
        if require_rgba:
            require(image.mode == 'RGBA', 'Output texture must be an RGBA PNG.')
        require(list(image.size) == size, f'Unexpected native texture size: {image.size}, expected {size}')
        image.verify()
    with Image.open(io.BytesIO(data)) as image:
        image.load()
        # Installed originals may use indexed PNG palettes with a tRNS alpha table.
        # Decode those losslessly for comparison; release outputs remain strict RGBA.
        return np.array(image.convert('RGBA'))


def check_profile(manifest):
    require(PROFILE.resolve() == Path(manifest['profile']).resolve(), 'Manifest targets a different profile.')
    data = strict_json((PROFILE / 'minecraftinstance.json').read_text('utf-8-sig'))
    require(data.get('name') == 'Aetherfall 2.0', 'Unexpected CurseForge profile name.')
    require(data.get('gameVersion') == manifest['minecraft'] == '1.21.1', 'Unexpected Minecraft version.')
    loader = data.get('baseModLoader', {})
    require(loader.get('name') == 'neoforge-' + manifest['neoforge'], 'Unexpected loader identity.')
    require(loader.get('forgeVersion') == manifest['neoforge'] == '21.1.259', 'Unexpected NeoForge version.')
    return {'name': data['name'], 'minecraft': data['gameVersion'], 'loader': loader['name']}


def fresh_process_audit():
    """Inspect command lines privately, output only non-secret classifications."""
    require(os.name == 'nt', 'The live process guard is implemented for Windows only.')
    query = "Get-CimInstance Win32_Process | Where-Object { $_.Name -match '^javaw?\\.exe$' } | Select-Object ProcessId,Name,CreationDate,CommandLine | ConvertTo-Json -Compress"
    result = subprocess.run(['powershell.exe', '-NoProfile', '-Command', query],
                            capture_output=True, text=True, encoding='utf-8', errors='replace', check=True)
    rows = strict_json(result.stdout) if result.stdout.strip() else []
    if isinstance(rows, dict):
        rows = [rows]
    target = str(PROFILE.resolve()).replace('/', '\\').casefold()
    audit = []
    blocked = []
    for row in rows:
        command = row.get('CommandLine') or ''
        normalized = command.replace('/', '\\').casefold()
        match = re.search(r'--gameDir(?:=|\s+)(?:"([^"]+)"|([^\s]+))', command, re.I)
        game_dir = (match.group(1) or match.group(2)) if match else None
        state = 'unidentified_java'
        if target in normalized:
            state = 'target_profile_running'
        elif game_dir and Path(game_dir).is_absolute():
            state = 'other_profile_running'
        created = row.get('CreationDate')
        created_match = re.fullmatch(r'/Date\((\d+)(?:[+-]\d+)?\)/', created or '')
        identity = str(row['ProcessId']) + '@' + (created_match.group(1) if created_match else str(created))
        if state == 'unidentified_java' and identity in CONFIRMED_OTHER_JAVA:
            state = 'other_profile_explicitly_confirmed'
        entry = {'pid': row['ProcessId'], 'name': row['Name'], 'creation': created, 'confirmation_identity': identity,
                 'classification': state, 'game_directory': game_dir}
        audit.append(entry)
        if state not in {'other_profile_running', 'other_profile_explicitly_confirmed'}:
            blocked.append(entry)
    require(not blocked, 'Live process guard blocked this change: ' + json.dumps(blocked, ensure_ascii=True))
    return {'checked_at': datetime.datetime.now(datetime.timezone.utc).isoformat(), 'java_processes': audit}


def replace_selection(data, old_name, new_name):
    matches = list(SELECTION.finditer(data))
    require(len(matches) == 1, 'Expected exactly one resourcePacks line.')
    match = matches[0]
    old_order = strict_json(match.group(1))
    require(isinstance(old_order, list) and all(isinstance(x, str) for x in old_order), 'Invalid resource pack selection.')
    old_entry, new_entry = 'file/' + old_name, 'file/' + new_name
    require(old_order.count(old_entry) == 1, 'Expected old custom pack selected exactly once.')
    require(new_entry not in old_order, 'New custom pack is already selected.')
    companions = [x for x in old_order if x.startswith('file/' + PREFIX)]
    require(companions == [old_entry], 'Unexpected extra custom companion selection.')
    new_order = [new_entry if x == old_entry else x for x in old_order]
    encoded = json.dumps(new_order, ensure_ascii=True, separators=(',', ':')).encode('ascii')
    after = data[:match.start(1)] + encoded + data[match.end(1):]
    require(SELECTION.sub(b'resourcePacks:[]', data) == SELECTION.sub(b'resourcePacks:[]', after), 'Unrelated options changed.')
    require([x for x in old_order if x != old_entry] == [x for x in new_order if x != new_entry], 'Other pack ordering changed.')
    return after, old_order, new_order


def load_manifest(path):
    raw = Path(path).read_bytes()
    manifest = strict_json(raw.decode('utf-8-sig'))
    require(manifest.get('schema_version') == 1, 'Unsupported manifest schema.')
    require(re.fullmatch(r'\d+\.\d+\.\d+', manifest['release_version']), 'Invalid release version.')
    require(manifest['pack_format'] == 34, 'Minecraft 1.21.1 resource pack format must be 34.')
    expected_name = PREFIX + manifest['release_version'] + '-mc1.21.1.zip'
    require(manifest['pack_name'] == expected_name, 'Unexpected output pack name.')
    require(Path(manifest['replace']['pack_name']).name == manifest['replace']['pack_name'], 'Invalid old pack filename.')
    require(manifest['replace']['pack_name'].startswith(PREFIX), 'Old pack is not this companion.')
    require(manifest['replace']['pack_name'] != manifest['pack_name'], 'Update requires a different pack filename.')
    require(isinstance(manifest['assets'], list) and manifest['assets'], 'Explicit approved assets are required.')
    return manifest, sha(raw)


def validate_assets(manifest):
    check_profile(manifest)
    baseline = PROFILE / 'resourcepacks' / manifest['replace']['pack_name']
    require(file_sha(baseline) == manifest['replace']['sha256'], 'Installed custom pack differs from the pinned baseline.')
    payloads, reports = {}, []
    with zipfile.ZipFile(baseline) as old_zip:
        require(old_zip.testzip() is None, 'Installed baseline ZIP is corrupt.')
        for item in manifest['assets']:
            require(item.get('approved') is True and bool(item.get('approval_note')), 'Asset lacks explicit approval: ' + item.get('id', '?'))
            archive = item['archive_path']
            require(re.fullmatch(r'assets/[a-z0-9_.-]+/textures/[a-z0-9_./-]+\.png', archive), 'Invalid texture archive path.')
            require('..' not in PurePosixPath(archive).parts and archive not in payloads, 'Duplicate or escaping texture path.')
            source = project_file(item['source'])
            data = source.read_bytes()
            require(sha(data) == item['sha256'], 'Approved source hash changed: ' + item['id'])
            image = validate_png(data, item['size'])
            validation = item['validation']
            if validation['kind'] == 'preserve_installed':
                require(data == old_zip.read(archive), 'Previously approved installed asset changed: ' + item['id'])
            elif validation['kind'] == 'exact_alpha':
                original_data = project_file(validation['original']).read_bytes()
                require(sha(original_data) == validation['original_sha256'], 'Native reference hash changed.')
                original = validate_png(original_data, item['size'], require_rgba=False)
                require(np.array_equal(image[:, :, 3], original[:, :, 3]), 'Original transparency changed: ' + item['id'])
                width, height = item['size']
                for rect in validation.get('protected_rects', []):
                    require(len(rect) == 4 and all(type(x) is int for x in rect), 'Invalid protected rectangle.')
                    x0, y0, x1, y1 = rect
                    require(0 <= x0 < x1 <= width and 0 <= y0 < y1 <= height, 'Protected rectangle out of bounds.')
                    require(np.array_equal(image[y0:y1, x0:x1], original[y0:y1, x0:x1]), 'Protected native detail changed.')
            else:
                raise ValueError('Unsupported texture validation: ' + validation['kind'])
            payloads[archive] = data
            reports.append({'id': item['id'], 'archive_path': archive, 'sha256': sha(data),
                            'size': item['size'], 'validation': validation['kind'], 'approved': True})
    return payloads, reports


def expected_zip_payloads(manifest, payloads):
    mcmeta = {'pack': {'pack_format': manifest['pack_format'], 'description': manifest['description']}}
    credits = ('Aetherfall Whimscape Companion ' + manifest['release_version'] + '\n'
               "Uso pessoal em Aetherfall 2.0 / Minecraft 1.21.1.\n"
               "Whimscape e referencia visual de Kavast; este complemento nao e oficial.\n"
               "Modelos e layout UV pertencem aos respectivos mods. Arte derivada nao recebe nova licenca de redistribuicao.\n"
               "Arte gerada com ImageGen; recortes originais preservados nos novos atlas.\n"
               "Cobertura parcial: " + manifest['coverage_note'] + '\n'
               "Verificacao offline; Minecraft, BSL e animacoes ainda nao testados.\n")
    return {'pack.mcmeta': json_bytes(mcmeta), 'CREDITS.txt': credits.encode('utf-8'), **payloads}


def check_zip(path, expected):
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        require(len(names) == len(set(names)) and set(names) == set(expected), 'Unexpected ZIP contents.')
        require(archive.testzip() is None, 'ZIP CRC validation failed.')
        for name, data in expected.items():
            require(archive.read(name) == data, 'ZIP member differs: ' + name)
        metadata = strict_json(archive.read('pack.mcmeta'))
        require(metadata['pack']['pack_format'] == 34, 'ZIP pack format differs.')


def build(manifest_path):
    manifest, manifest_sha = load_manifest(manifest_path)
    payloads, reports = validate_assets(manifest)
    expected = expected_zip_payloads(manifest, payloads)
    out = ROOT / 'dist'
    out.mkdir(exist_ok=True)
    target = out / manifest['pack_name']
    temporary = out / (target.name + '.' + uuid.uuid4().hex + '.tmp')
    try:
        with zipfile.ZipFile(temporary, 'w', zipfile.ZIP_DEFLATED) as archive:
            for name, data in expected.items():
                entry = zipfile.ZipInfo(name, date_time=(2000, 1, 1, 0, 0, 0))
                entry.compress_type = zipfile.ZIP_DEFLATED
                archive.writestr(entry, data)
        check_zip(temporary, expected)
        os.replace(temporary, target)
    finally:
        if temporary.exists():
            temporary.unlink()
    release = {'schema_version': 1, 'pack': target.name, 'sha256': file_sha(target),
               'manifest_sha256': manifest_sha, 'version': manifest['release_version'],
               'assets': reports, 'custom_texture_count': len(reports), 'runtime_tested': False,
               'status': 'offline-validated personal test release', 'coverage_note': manifest['coverage_note']}
    release_path = out / ('release-' + manifest['release_version'] + '.json')
    release_path.write_bytes(json_bytes(release))
    return {'pack': str(target), 'release': str(release_path), **release}


def make_plan(manifest_path, release_path):
    manifest, manifest_sha = load_manifest(manifest_path)
    release = strict_json(Path(release_path).read_text('utf-8-sig'))
    require(release['manifest_sha256'] == manifest_sha, 'Manifest changed; rebuild before installation.')
    require(release['pack'] == manifest['pack_name'] and release['version'] == manifest['release_version'], 'Release identity mismatch.')
    payloads, reports = validate_assets(manifest)
    source = ROOT / 'dist' / release['pack']
    require(file_sha(source) == release['sha256'], 'Release ZIP hash differs.')
    check_zip(source, expected_zip_payloads(manifest, payloads))
    old_path = PROFILE / 'resourcepacks' / manifest['replace']['pack_name']
    new_path = PROFILE / 'resourcepacks' / release['pack']
    require(not new_path.exists(), 'Refusing to overwrite an existing new-version pack.')
    options = PROFILE / 'options.txt'
    before = options.read_bytes()
    after, old_order, new_order = replace_selection(before, old_path.name, new_path.name)
    audit = fresh_process_audit()
    return {'manifest': manifest, 'release': release, 'source': source, 'old_path': old_path,
            'new_path': new_path, 'options': options, 'before': before, 'after': after,
            'old_order': old_order, 'new_order': new_order, 'process_audit': audit}


def atomic_write(path, data):
    path = Path(path)
    temp = path.with_name('.' + path.name + '.' + uuid.uuid4().hex + '.tmp')
    try:
        with temp.open('xb') as stream:
            stream.write(data)
            stream.flush()
            os.fsync(stream.fileno())
        os.replace(temp, path)
    finally:
        if temp.exists():
            temp.unlink()


def preservation_snapshot(exclude=()):
    excluded = {Path(x).resolve() for x in exclude}
    paths = list((PROFILE / 'resourcepacks').rglob('*')) + list((PROFILE / 'mods').glob('*.jar'))
    paths += [PROFILE / 'config/iris.properties', PROFILE / 'config/DistantHorizons.toml']
    return {str(p.resolve()): file_sha(p) for p in paths if p.is_file() and p.resolve() not in excluded}


def install(manifest_path, release_path):
    plan = make_plan(manifest_path, release_path)
    old, new, options = plan['old_path'], plan['new_path'], plan['options']
    baseline = preservation_snapshot([old])
    process_audit = fresh_process_audit()
    require(options.read_bytes() == plan['before'], 'Options changed during preparation.')
    require(file_sha(old) == plan['manifest']['replace']['sha256'], 'Old pack changed during preparation.')
    stamp = datetime.datetime.now().strftime('%Y%m%d-%H%M%S') + '-' + uuid.uuid4().hex[:6]
    backup = PROFILE / 'backups' / ('codex-whimscape-update-' + stamp)
    backup.mkdir(parents=True, exist_ok=False)
    (backup / 'options.txt.before').write_bytes(plan['before'])
    shutil.copyfile(old, backup / old.name)
    shutil.copyfile(Path(__file__).resolve(), backup / 'release_update.py')
    require(file_sha(backup / old.name) == plan['manifest']['replace']['sha256'], 'Backup hash verification failed.')
    require((backup / 'options.txt.before').read_bytes() == plan['before'], 'Options backup verification failed.')
    receipt = {'schema_version': 1, 'status': 'prepared', 'timestamp': datetime.datetime.now().astimezone().isoformat(),
               'profile': str(PROFILE), 'backup': str(backup), 'old_pack': old.name, 'new_pack': new.name,
               'old_sha256': file_sha(old), 'new_sha256': plan['release']['sha256'],
               'options_before_sha256': sha(plan['before']), 'options_after_sha256': sha(plan['after']),
               'old_order': plan['old_order'], 'new_order': plan['new_order'],
               'runtime_tested': False, 'process_audit': process_audit,
               'only_options_resourcePacks_line_changed': True, 'assets': plan['release']['assets'],
               'protected_hashes_verified': baseline, 'rollback_command': 'python release_update.py rollback --receipt receipt.json'}
    receipt_path = backup / 'receipt.json'
    receipt_path.write_bytes(json_bytes(receipt))
    new_created = False
    old_removed = False
    try:
        fresh_process_audit()
        require(not new.exists(), 'New pack appeared during preparation.')
        require(options.read_bytes() == plan['before'], 'Options changed after backup.')
        require(file_sha(old) == receipt['old_sha256'], 'Old pack changed after backup.')
        # Exclusive creation never overwrites a file created by another process.
        with new.open('xb') as stream:
            new_created = True
            stream.write(plan['source'].read_bytes())
            stream.flush()
            os.fsync(stream.fileno())
        require(file_sha(new) == receipt['new_sha256'], 'Installed ZIP hash differs.')
        fresh_process_audit()
        require(options.read_bytes() == plan['before'], 'Options changed during copy.')
        atomic_write(options, plan['after'])
        require(options.read_bytes() == plan['after'], 'Written options differ.')
        require(file_sha(old) == receipt['old_sha256'], 'Old ZIP changed; refusing deletion.')
        old.unlink()
        old_removed = True
        require(preservation_snapshot([new]) == baseline, 'An unrelated protected file changed; see receipt.')
        receipt['status'] = 'installed_verified'
    except Exception as error:
        # Revert our own changes only. Never overwrite a concurrently modified file.
        errors = []
        try:
            if old_removed and not old.exists():
                shutil.copyfile(backup / old.name, old)
            if options.read_bytes() == plan['after']:
                atomic_write(options, plan['before'])
            elif options.read_bytes() != plan['before']:
                errors.append('options changed externally; retained without overwrite')
            if new_created and new.exists():
                if file_sha(new) == receipt['new_sha256']:
                    new.unlink()
                else:
                    errors.append('new pack changed externally; retained without overwrite')
        except Exception as rollback_error:
            errors.append(str(rollback_error))
        receipt['status'] = 'failed_reverted' if not errors else 'failed_needs_review'
        receipt['failure'] = str(error)
        receipt['rollback_notes'] = errors
        receipt_path.write_bytes(json_bytes(receipt))
        raise
    receipt_path.write_bytes(json_bytes(receipt))
    (ROOT / 'dist' / ('installation-receipt-' + plan['manifest']['release_version'] + '.json')).write_bytes(json_bytes(receipt))
    return {'status': receipt['status'], 'backup': str(backup), 'receipt': str(receipt_path),
            'installed_pack': str(new), 'sha256': receipt['new_sha256'], 'assets': len(receipt['assets']), 'runtime_tested': False}


def rollback(receipt_path):
    receipt_path = Path(receipt_path).resolve()
    receipt = strict_json(receipt_path.read_text('utf-8-sig'))
    require(Path(receipt['profile']).resolve() == PROFILE.resolve(), 'Receipt targets a different profile.')
    require(receipt['status'] == 'installed_verified', 'Receipt does not describe a completed install.')
    require(receipt_path.parent == Path(receipt['backup']).resolve(), 'Receipt is outside its recorded backup.')
    old = PROFILE / 'resourcepacks' / receipt['old_pack']
    new = PROFILE / 'resourcepacks' / receipt['new_pack']
    require(old.parent == new.parent == PROFILE / 'resourcepacks', 'Invalid pack path in receipt.')
    require(not old.exists(), 'Old filename already exists; refusing to overwrite it.')
    require(file_sha(new) == receipt['new_sha256'], 'Installed new pack has changed.')
    original = receipt_path.parent / old.name
    require(file_sha(original) == receipt['old_sha256'], 'Backup ZIP hash differs.')
    options = PROFILE / 'options.txt'
    before = options.read_bytes()
    after, _, _ = replace_selection(before, new.name, old.name)
    fresh_process_audit()
    rollback_options = receipt_path.parent / ('options.txt.before-rollback-' + uuid.uuid4().hex[:8])
    rollback_options.write_bytes(before)
    with old.open('xb') as stream:
        stream.write(original.read_bytes())
    require(file_sha(old) == receipt['old_sha256'], 'Restored pack hash differs.')
    try:
        fresh_process_audit()
        require(options.read_bytes() == before, 'Options changed while preparing rollback.')
        atomic_write(options, after)
        require(file_sha(new) == receipt['new_sha256'], 'New pack changed during rollback.')
        new.unlink()
    except Exception:
        if options.read_bytes() == after:
            atomic_write(options, before)
        if old.exists() and file_sha(old) == receipt['old_sha256']:
            old.unlink()
        raise
    receipt['status'] = 'rolled_back'
    receipt['rollback_timestamp'] = datetime.datetime.now().astimezone().isoformat()
    receipt['rollback_options_snapshot'] = str(rollback_options)
    receipt_path.write_bytes(json_bytes(receipt))
    return {'status': 'rolled_back', 'restored_pack': old.name, 'other_current_options_preserved': True}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='command', required=True)
    for action in ['build', 'plan', 'install']:
        command = sub.add_parser(action)
        command.add_argument('--manifest', type=Path, required=True)
        if action != 'build':
            command.add_argument('--release', type=Path, required=True)
            command.add_argument('--confirmed-other-java', action='append', default=[], metavar='PID@CREATION_MILLISECONDS',
                                 help='Only after this exact running process was independently confirmed as another profile; never bypasses a detected target profile.')
    command = sub.add_parser('rollback')
    command.add_argument('--receipt', type=Path, required=True)
    command.add_argument('--confirmed-other-java', action='append', default=[], metavar='PID@CREATION_MILLISECONDS')
    args = parser.parse_args()
    CONFIRMED_OTHER_JAVA.update(getattr(args, 'confirmed_other_java', []))
    if args.command == 'build':
        result = build(args.manifest)
    elif args.command == 'plan':
        plan = make_plan(args.manifest, args.release)
        result = {'status': 'read_only_plan_validated', 'profile': str(PROFILE),
                  'replace': plan['old_path'].name, 'with': plan['new_path'].name,
                  'custom_texture_count': len(plan['release']['assets']),
                  'other_selection_entries_preserved': True, 'runtime_tested': False,
                  'process_audit': plan['process_audit']}
    elif args.command == 'install':
        result = install(args.manifest, args.release)
    else:
        result = rollback(args.receipt)
    print(json.dumps(result, ensure_ascii=True, indent=2))


if __name__ == '__main__':
    main()
