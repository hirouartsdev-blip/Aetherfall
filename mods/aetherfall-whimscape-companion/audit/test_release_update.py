"""Meaningful transaction tests use an isolated temporary profile, never Aetherfall."""
from pathlib import Path
import io
import json
import sys
import tempfile
import unittest
from unittest import mock
import zipfile

import numpy as np
from PIL import Image

PROJECT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT))
import release_update as release
import restore_texture_alpha as alpha


def png(array):
    stream = io.BytesIO()
    Image.fromarray(array).save(stream, format='PNG')
    return stream.getvalue()


class SafeUpdateTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix='companion-install-test-')
        self.root = Path(self.temp.name) / 'project'
        self.profile = Path(self.temp.name) / 'Aetherfall 2.0'
        for folder in [self.root / 'generated', self.root / 'references', self.profile / 'resourcepacks',
                       self.profile / 'mods', self.profile / 'config', self.profile / 'saves' / 'Preserved World']:
            folder.mkdir(parents=True)
        self.patchers = [mock.patch.object(release, 'ROOT', self.root), mock.patch.object(release, 'PROFILE', self.profile),
                         mock.patch.object(release, 'fresh_process_audit', return_value={'test_only': True})]
        for patcher in self.patchers:
            patcher.start()
        self.old_name = release.PREFIX + '0.1.0-mc1.21.1.zip'
        self.new_name = release.PREFIX + '0.2.0-mc1.21.1.zip'
        original = np.full((8, 8, 4), 255, dtype=np.uint8)
        original[2:5, 3:5, 3] = 0
        candidate = original.copy()
        candidate[:, :, :3] = [220, 210, 185]
        candidate[0:2, 0:2] = original[0:2, 0:2]
        self.original_data = png(original)
        self.candidate_data = png(candidate)
        (self.root / 'references/native.png').write_bytes(self.original_data)
        (self.root / 'generated/approved.png').write_bytes(self.candidate_data)
        self.old = self.profile / 'resourcepacks' / self.old_name
        with zipfile.ZipFile(self.old, 'w') as z:
            z.writestr('pack.mcmeta', '{"pack":{"pack_format":34,"description":"old"}}')
        metadata = {'name': 'Aetherfall 2.0', 'gameVersion': '1.21.1',
                    'baseModLoader': {'name': 'neoforge-21.1.259', 'forgeVersion': '21.1.259'}}
        (self.profile / 'minecraftinstance.json').write_bytes(release.json_bytes(metadata))
        self.before = b'# preserve\r\ngamma:0.6\r\nresourcePacks:["vanilla","file/' + self.old_name.encode() + b'","white_icons"]\r\nlang:pt_br\r\n'
        (self.profile / 'options.txt').write_bytes(self.before)
        (self.profile / 'resourcepacks/unrelated.zip').write_bytes(b'unrelated resource pack')
        (self.profile / 'mods/protected.jar').write_bytes(b'mod')
        (self.profile / 'config/iris.properties').write_bytes(b'shaderPack=Keep.zip\r\n')
        (self.profile / 'saves/Preserved World/level.dat').write_bytes(b'never touch world')
        self.manifest = {
            'schema_version': 1, 'release_version': '0.2.0', 'profile': str(self.profile),
            'minecraft': '1.21.1', 'neoforge': '21.1.259', 'pack_format': 34, 'pack_name': self.new_name,
            'replace': {'pack_name': self.old_name, 'sha256': release.file_sha(self.old)},
            'description': 'isolated test', 'coverage_note': 'isolated test',
            'assets': [{'id': 'test-armor', 'archive_path': 'assets/test/textures/armor.png',
                        'source': 'generated/approved.png', 'sha256': release.sha(self.candidate_data), 'size': [8, 8],
                        'approved': True, 'approval_note': 'test fixture only',
                        'validation': {'kind': 'exact_alpha', 'original': 'references/native.png',
                                       'original_sha256': release.sha(self.original_data), 'protected_rects': [[0, 0, 2, 2]]}}]}
        self.manifest_path = self.root / 'approved.json'
        self.manifest_path.write_bytes(release.json_bytes(self.manifest))
        self.release_path = self.root / 'dist/release-0.2.0.json'

    def tearDown(self):
        for patcher in reversed(self.patchers):
            patcher.stop()
        self.temp.cleanup()

    def inventory(self):
        return {str(x.relative_to(self.profile)): release.file_sha(x) for x in self.profile.rglob('*') if x.is_file()}

    def test_build_and_plan_are_read_only(self):
        before = self.inventory()
        first = release.build(self.manifest_path)
        second = release.build(self.manifest_path)
        self.assertEqual(first['sha256'], second['sha256'])
        release.make_plan(self.manifest_path, self.release_path)
        self.assertEqual(before, self.inventory())

    def test_install_rollback_preserve_live_unrelated_options_and_world(self):
        release.build(self.manifest_path)
        result = release.install(self.manifest_path, self.release_path)
        self.assertFalse(self.old.exists())
        self.assertTrue((self.profile / 'resourcepacks' / self.new_name).exists())
        installed_options = (self.profile / 'options.txt').read_bytes()
        self.assertEqual(installed_options, self.before.replace(self.old_name.encode(), self.new_name.encode()))
        # Simulate user edits after installation; rollback must keep these edits.
        user_options = installed_options.replace(b'gamma:0.6', b'gamma:0.8').replace(b'"white_icons"]', b'"white_icons","new_user_pack"]')
        (self.profile / 'options.txt').write_bytes(user_options)
        release.rollback(result['receipt'])
        self.assertEqual((self.profile / 'options.txt').read_bytes(), user_options.replace(self.new_name.encode(), self.old_name.encode()))
        self.assertTrue(self.old.exists())
        self.assertFalse((self.profile / 'resourcepacks' / self.new_name).exists())
        self.assertEqual((self.profile / 'saves/Preserved World/level.dat').read_bytes(), b'never touch world')
        self.assertEqual((self.profile / 'config/iris.properties').read_bytes(), b'shaderPack=Keep.zip\r\n')

    def test_write_failure_restores_transaction(self):
        release.build(self.manifest_path)
        with mock.patch.object(release, 'atomic_write', side_effect=OSError('simulated write failure')):
            with self.assertRaises(OSError):
                release.install(self.manifest_path, self.release_path)
        self.assertEqual((self.profile / 'options.txt').read_bytes(), self.before)
        self.assertTrue(self.old.exists())
        self.assertFalse((self.profile / 'resourcepacks' / self.new_name).exists())
        receipt = next((self.profile / 'backups').glob('*/receipt.json'))
        self.assertEqual(json.loads(receipt.read_text('utf-8'))['status'], 'failed_reverted')

    def test_failure_after_old_pack_removal_restores_old_pack(self):
        release.build(self.manifest_path)
        baseline = release.preservation_snapshot([self.old])
        with mock.patch.object(release, 'preservation_snapshot', side_effect=[baseline, {'changed': 'external'}]):
            with self.assertRaises(ValueError):
                release.install(self.manifest_path, self.release_path)
        self.assertEqual((self.profile / 'options.txt').read_bytes(), self.before)
        self.assertEqual(release.file_sha(self.old), self.manifest['replace']['sha256'])
        self.assertFalse((self.profile / 'resourcepacks' / self.new_name).exists())

    def test_process_block_happens_before_profile_writes(self):
        release.build(self.manifest_path)
        before = self.inventory()
        with mock.patch.object(release, 'fresh_process_audit', side_effect=ValueError('target running')):
            with self.assertRaises(ValueError):
                release.install(self.manifest_path, self.release_path)
        self.assertEqual(self.inventory(), before)

    def test_changed_manifest_or_unapproved_asset_rejected(self):
        release.build(self.manifest_path)
        self.manifest['assets'][0]['approved'] = False
        self.manifest_path.write_bytes(release.json_bytes(self.manifest))
        with self.assertRaises(ValueError):
            release.make_plan(self.manifest_path, self.release_path)
        with self.assertRaises(ValueError):
            release.build(self.manifest_path)

    def test_alpha_or_protected_face_changes_are_rejected(self):
        data = np.full((8, 8, 4), [220, 210, 185, 255], dtype=np.uint8)
        # A filled cutout cannot be excused by repinning the candidate's hash.
        bad = png(data)
        (self.root / 'generated/approved.png').write_bytes(bad)
        self.manifest['assets'][0]['sha256'] = release.sha(bad)
        self.manifest_path.write_bytes(release.json_bytes(self.manifest))
        with self.assertRaisesRegex(ValueError, 'transparency'):
            release.build(self.manifest_path)
        with Image.open(io.BytesIO(self.original_data)) as image:
            data[:, :, 3] = np.array(image)[:, :, 3]
        # Even with exact alpha, guarded native face/detail pixels must stay native.
        bad = png(data)
        (self.root / 'generated/approved.png').write_bytes(bad)
        self.manifest['assets'][0]['sha256'] = release.sha(bad)
        self.manifest_path.write_bytes(release.json_bytes(self.manifest))
        with self.assertRaisesRegex(ValueError, 'Protected native detail'):
            release.build(self.manifest_path)

    def test_alpha_restore_has_no_implicit_face_guard(self):
        raw = np.full((8, 8, 4), [80, 120, 150, 255], dtype=np.uint8)
        candidate = self.root / 'generated/raw.png'
        candidate.write_bytes(png(raw))
        output = self.root / 'generated/fixed.png'
        alpha.restore(self.root / 'references/native.png', candidate, output, [[0, 0, 2, 2]])
        with Image.open(output) as image:
            actual = np.array(image)
        with Image.open(io.BytesIO(self.original_data)) as image:
            original = np.array(image)
        self.assertTrue(np.array_equal(actual[:, :, 3], original[:, :, 3]))
        self.assertTrue(np.array_equal(actual[:2, :2], original[:2, :2]))
        self.assertEqual(actual[7, 7, :3].tolist(), [80, 120, 150])


if __name__ == '__main__':
    unittest.main(verbosity=2)
