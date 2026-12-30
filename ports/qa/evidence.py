"""Record only observed test events, screenshots, dependency names and local artifact hashes."""
from collections import Counter
from hashlib import sha256, sha512
import json
import re
import shutil
from pathlib import Path

from client import BUILD
from checks import LOCK

TIMING = re.compile(r'frames mode=(bound|off) n=(\d+) p50=([\d.]+) p95=([\d.]+) p99=([\d.]+) ms')
THREAD = re.compile(r'render-thread mode=(bound|off) cpuMs=([\d.]+) bytes=([\d.]+)')


def summarize(log, passed):
    lines = log.read_text(encoding='utf8', errors='replace').splitlines()
    events = [line.split('RC_TEST ', 1)[-1] for line in lines if 'RC_TEST ' in line]
    timings = [dict(mode=m[1], n=int(m[2]), p50=float(m[3]), p95=float(m[4]), p99=float(m[5]))
               for line in events if (m := TIMING.search(line))]
    thread = [m for line in events if (m := THREAD.search(line))]
    if thread:
        for window, match in zip(timings, thread, strict=True):
            if window['mode'] != match[1]:
                raise ValueError('Render-thread measurement does not match timing window')
            window.update(cpu_ms=float(match[2]), allocated_bytes=int(match[3]))
    errors = Counter()
    for line in lines:
        if not re.search(r'/(?:ERROR|FATAL)\]', line):
            continue
        if re.search('realms|fetch user properties|access token|authentication server|profile key pair|failed to verify authentication', line, re.I):
            continue
        errors[line.split(']: ')[-1][:160]] += 1
    return {'passed': passed and 'PASS' in events and not any(e.startswith('FAIL') for e in events),
            'events': events, 'timings_ms': timings, 'errors_to_review': dict(errors)}


def record(project, loader, label, passed):
    key = f'{project.name}-{loader}'
    game = project / loader / 'run/qa'
    output = BUILD / 'proof' / key / label
    if label in ('.', '..') or Path(label).name != label or output.resolve() != output.absolute():
        raise ValueError(label)
    output.mkdir(parents=True, exist_ok=True)
    log = BUILD / f'{key}-{label}.log'
    result = summarize(log, passed)
    if any('ETFState stack' in error for error in result['errors_to_review']):
        result['passed'] = False
    props = dict(line.split('=', 1) for line in (project / 'gradle.properties').read_text(encoding='utf-8-sig').splitlines()
                 if '=' in line and not line.startswith('#'))
    result['minecraft'] = project.name
    result['loader'] = loader
    result['suite'] = project.parent.name
    result['loader_version'] = props[('fabric_loader' if loader == 'fabric' else loader) + '_version']
    result['mods'] = {}
    result['fixtures'] = []
    pinned = {entry['sha512'] for entry in LOCK['files'].values()}
    for file in sorted((game / 'mods').glob('*.jar')):
        data = file.read_bytes()
        result['mods'][file.name] = sha256(data).hexdigest()
        checksum = sha512(data).hexdigest()
        if checksum in pinned:
            result['fixtures'].append(checksum)
    result['screenshots'] = {}
    if project.parent.name in ('flight', 'control-flight', 'animated', 'animated-before'):
        for kind, file in [('resource', game / 'resourcepacks/rc-animation.zip'), ('shader', game / 'shaderpacks/rc-shader.zip')]:
            if file.is_file() and (kind == 'resource' or 'Iris shaders=true' in result['events']):
                result[kind + '_sha256'] = sha256(file.read_bytes()).hexdigest()
        if result['passed'] and project.parent.name.endswith('flight'):
            if not (game / 'flight.csv').is_file() or not any(e.startswith('flight mode=') for e in result['events']):
                result['passed'] = False
            else:
                shutil.copyfile(game / 'flight.csv', output / 'flight.csv')
                result['flight_sha256'] = sha256((output / 'flight.csv').read_bytes()).hexdigest()
    for path in (game / 'screenshots').glob('*.png'):
        if not any(e.startswith('screenshot ') and path.name in e for e in result['events']):
            continue
        data = path.read_bytes()
        if not data.startswith(b'\x89PNG\r\n\x1a\n'):
            raise ValueError(path)
        result['screenshots'][path.name] = sha256(data).hexdigest()
        shutil.copyfile(path, output / path.name)
    if result['timings_ms'] and result['passed']:
        if [sample['mode'] for sample in result['timings_ms']] != ['bound', 'off', 'off', 'bound']:
            result['passed'] = False
        shots = result['screenshots']
        if not {'bound.png', 'off.png', 'classic.png', 'third.png', 'model.png'} <= shots.keys():
            result['passed'] = False
        if shots.get('bound.png') == shots.get('off.png'):
            result['passed'] = False
    if project.parent.name.startswith('control') and any(n.startswith('realcamera-' + project.name + '-') for n in result['mods']):
        raise ValueError('Control included Real Camera')
    (output / 'result.json').write_text(json.dumps(result, indent=2, ensure_ascii=False) + '\n', encoding='utf8')
    if result['errors_to_review']:
        print('Check client errors in', output / 'result.json')
    return result['passed']
