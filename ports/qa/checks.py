"""Share the same receipt checks between matrix resume and packaging."""
from hashlib import sha256
import json
from pathlib import Path

from versions import DEVELOPMENT, DEV_TARGET, TARGETS

QA = Path(__file__).resolve().parent
LOCK = json.loads((QA / 'mods.lock.json').read_bytes())
PROFILES = {
    'minimal': ['--no-cloth'],
    'mods': ['--pack', '--cpm'],
    'menu': ['--menu-only'],
    'first-person': ['--pack', '--first-person'],
    'freecam': ['--pack', '--freecam'],
    'movement': ['--pack', '--movement'],
}
OPTIONAL = {'first-person': 'first-person-model', 'freecam': 'freecam', 'mods': 'custom-player-models'}


def check_run(version, loader, label, jar, sha):
    if not label or label in ('.', '..') or Path(label).name != label:
        raise ValueError(label)
    key = f'{version}-{loader}'
    path = QA.parents[1] / 'build/proof' / key / label / 'result.json'
    run = json.loads(path.read_bytes())
    if not (run['passed'] and run['minecraft'] == version and run['loader'] == loader
            and run['mods'].get(jar.name) == sha):
        raise ValueError(f'{path} is not a passing client test for {jar.name} ({sha})')
    for name, checksum in run['screenshots'].items():
        if Path(name).name != name or sha256(path.with_name(name).read_bytes()).hexdigest() != checksum:
            raise ValueError(f'Invalid screenshot in {path}')
    if label not in PROFILES:
        return
    cfg = DEV_TARGET if version == DEVELOPMENT else TARGETS[version]
    expected_loader = cfg['fabric_loader'] if loader == 'fabric' else cfg['loader_version']
    if run.get('loader_version') != expected_loader:
        raise ValueError(f'Loader changed since {path}')
    if label == 'movement':
        if not any(e.startswith('movement frames=') for e in run['events']):
            raise ValueError(f'Incomplete movement test in {path}')
        if not {'jump.png', 'sneaking.png'} <= run['screenshots'].keys():
            raise ValueError(f'Missing movement screenshots in {path}')
    else:
        if not run['timings_ms'] or not any(e.startswith('crosshair hit=') for e in run['events']):
            raise ValueError(f'Incomplete world test in {path}')
        if not any(e.startswith('editor draft preview') for e in run['events']):
            raise ValueError(f'Incomplete editor test in {path}')
    if label == 'menu' and 'Mod Menu without Cloth Config passed' not in run['events']:
        raise ValueError(f'Missing Mod Menu check in {path}')
    if label == 'freecam' and 'Freecam suspended and resumed binding' not in run['events']:
        raise ValueError(f'Missing Freecam test in {path}')
    packed = '--pack' in PROFILES[label]
    if label != 'movement' and packed != ('settings.png' in run['screenshots']):
        raise ValueError(f'Unexpected Cloth Config installation in {path}')
    fixtures = set()
    if loader == 'fabric' and version + '-api' in LOCK['profiles']:
        fixtures.update(LOCK['profiles'][version + '-api'].values())
    if packed:
        skip = set(OPTIONAL.values()) - {OPTIONAL.get(label)}
        fixtures.update(v for mod, v in LOCK['profiles'][key].items() if mod not in skip)
    if label == 'movement':
        fixtures.update(LOCK['profiles'].get(key + '-movement', {}).values())
    expected = {LOCK['files'][v]['sha512'] for v in fixtures}
    if expected != set(run.get('fixtures', [])):
        raise ValueError(f'Compatibility fixtures changed since {path}')
