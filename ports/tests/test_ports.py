"""Fast checks for the generator and local QA evidence. No game, network or third-party Python modules."""
import hashlib
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch
from urllib.parse import urlsplit

PORTS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PORTS))
sys.path.insert(0, str(PORTS / 'qa'))

import build
import checks
import client
import evidence
import versions


class PortTests(unittest.TestCase):
    def test_matrix_is_complete(self):
        self.assertEqual(build.TARGETS.keys(), build.LAYERS.keys())
        versions = build.versions_for(['all'])
        self.assertEqual(len(versions), 11)
        self.assertNotIn('1.21.1', versions)
        self.assertNotIn('1.20.1', versions)
        self.assertEqual(build.versions_for(['1.21.1']), ['1.21.1'])
        with self.assertRaises(ValueError):
            build.versions_for(['../common'])
        installers = json.loads((PORTS / 'qa/installers.json').read_bytes())
        for version, target in client.TARGETS.items():
            self.assertIn(target['loader_version'], installers)
            for loader in ('fabric', target['loader']):
                self.assertIn(f'{version}-{loader}', checks.LOCK['profiles'])
            for cloth in (True, False):
                self.assertNotRegex(client.adapter(version, cloth), r'@[A-Z_]+@')

    def test_shared_code_and_translations_follow_checkout(self):
        assets = Path('common/src/main/resources/assets/realcamera/lang')
        shared = ['api/RealCameraAPI', 'api/BindingResult', 'api/BindResult',
                  'util/ReferenceFrame', 'config/codec/ConfigFileMigrator']
        with tempfile.TemporaryDirectory() as directory, patch.object(build, 'BUILD', Path(directory)):
            for version, layers in build.LAYERS.items():
                project = build.generate(version)
                with self.subTest(version=version):
                    props = dict(line.split('=', 1) for line in (project / 'gradle.properties').read_text().splitlines()
                                 if '=' in line)
                    for key in ('mod_version', 'loom_version', 'moddev_version', 'fabric_loader_version'):
                        self.assertEqual(versions.PROPERTIES[key], props[key])
                    for name in shared:
                        path = client.PACKAGE / (name + '.java')
                        expected = (build.ROOT / path).read_text(encoding='utf8')
                        for layer in layers:
                            for before, after in build.RENAMES.get(layer, ()):
                                expected = expected.replace(before, after)
                        self.assertEqual(expected, (project / path).read_text(encoding='utf8'), name)
                    for source in (build.ROOT / assets).glob('*.json'):
                        translations = json.loads((project / assets / source.name).read_bytes())
                        for key, text in json.loads(source.read_bytes()).items():
                            self.assertEqual(text, translations[key], key)
                    if not version.startswith('1.19'):
                        path = client.PACKAGE / 'compat/EMFCompat.java'
                        self.assertEqual((build.ROOT / path).read_text(encoding='utf8'),
                                         (project / path).read_text(encoding='utf8'))

    def test_profile_downloads_are_pinned(self):
        files = checks.LOCK['files']
        used = {v for group in checks.LOCK['profiles'].values() for v in group.values()}
        self.assertEqual(files.keys(), used)
        for file in files.values():
            url = urlsplit(file['url'])
            self.assertEqual((url.scheme, url.hostname), ('https', 'cdn.modrinth.com'))
            self.assertTrue(url.path.endswith('.jar'))
            self.assertRegex(file['sha512'], '^[0-9a-f]{128}$')

    def test_repeated_generation_preserves_local_changes(self):
        with tempfile.TemporaryDirectory() as directory, patch.object(build, 'BUILD', Path(directory)):
            project = build.generate('1.21.11')
            source = project / client.PACKAGE / 'RealCameraCore.java'
            original = source.read_bytes()
            self.assertEqual(project, build.generate('1.21.11', check=True))
            source.write_bytes(original + b'// local change\n')
            with self.assertRaisesRegex(ValueError, 'local edits'):
                build.generate('1.21.11')
            with self.assertRaisesRegex(ValueError, 'do not match'):
                build.generate('1.21.11', check=True)
            self.assertTrue(source.read_bytes().endswith(b'// local change\n'))

    def test_reject_stale_client_receipts(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            folder = root / 'build/proof/1.21.11-fabric/mods'
            folder.mkdir(parents=True)
            log = folder / 'result.json'
            jar = root / 'realcamera.jar'
            image = folder / 'settings.png'
            image.write_bytes(b'original')
            profile = checks.LOCK['profiles']['1.21.11-fabric']
            fixture_ids = [v for k, v in profile.items() if k not in ('first-person-model', 'freecam')]
            run = dict(passed=True, minecraft='1.21.11', loader='fabric', mods={jar.name: 'current'},
                       loader_version=versions.SHARED['fabric_loader'],
                       screenshots={image.name: hashlib.sha256(image.read_bytes()).hexdigest()},
                       events=['crosshair hit=BLOCK', 'editor draft preview passed'], timings_ms=[{}],
                       fixtures=[checks.LOCK['files'][k]['sha512'] for k in fixture_ids])
            with patch.object(checks, 'QA', root / 'ports/qa'):
                args = ('1.21.11', 'fabric', 'mods', jar)
                log.write_text(json.dumps(run))
                checks.check_run(*args, 'current')
                with self.assertRaisesRegex(ValueError, 'not a passing'):
                    checks.check_run(*args, 'other')
                run['loader_version'] = 'outdated'
                log.write_text(json.dumps(run))
                with self.assertRaisesRegex(ValueError, 'Loader changed'):
                    checks.check_run(*args, 'current')
                run['loader_version'] = versions.SHARED['fabric_loader']
                run['fixtures'].pop()
                log.write_text(json.dumps(run))
                with self.assertRaisesRegex(ValueError, 'fixtures changed'):
                    checks.check_run(*args, 'current')
                image.write_bytes(b'changed')
                with self.assertRaisesRegex(ValueError, 'Invalid screenshot'):
                    checks.check_run(*args, 'current')

    def test_failed_client_cannot_pass_by_logging_a_later_success(self):
        with tempfile.TemporaryDirectory() as directory:
            log = Path(directory) / 'client.log'
            log.write_text('RC_TEST FAIL no target\nRC_TEST PASS\n')
            self.assertFalse(evidence.summarize(log, True)['passed'])
            log.write_text('RC_TEST PASS\n')
            self.assertFalse(evidence.summarize(log, False)['passed'])


if __name__ == '__main__':
    unittest.main()
