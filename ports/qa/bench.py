"""Compare two installable jars in separate clients, alternating the launch order."""
import argparse
from hashlib import sha256
import json
from pathlib import Path
import re
from statistics import median
import subprocess
import sys

from client import BUILD, QA

METRICS = ('p50', 'p95', 'p99', 'cpu_ms', 'allocated_bytes')


def summarize(runs):
    result = {}
    for which in ('before', 'after'):
        windows = [window for run in runs if run['which'] == which for window in run['timings_ms']]
        stats = {}
        for mode in ('bound', 'off'):
            group = [w for w in windows if w['mode'] == mode]
            stats[mode] = {metric: round(median(w[metric] for w in group), 5) for metric in METRICS}
            stats[mode]['frames'] = sum(w['n'] for w in group)
        stats['bound_minus_off'] = {m: round(stats['bound'][m] - stats['off'][m], 5) for m in METRICS}
        result[which] = stats
    return result


def compare(version, loader, baseline, label, pack, rounds, animation=None, shader=None, emf=None):
    key = f'{version}-{loader}'
    output = BUILD / 'proof' / key
    cfg = json.loads((QA.parent / 'targets.json').read_bytes())[version]
    current = BUILD / 'ports' / version / loader / 'build/libs' / f"realcamera-{key}-{cfg['mod']}.jar"
    for source in (baseline, current):
        if source.suffix != '.jar' or not source.is_file():
            raise FileNotFoundError(source)
    if not re.fullmatch(r'[a-zA-Z0-9_-]+', label) or rounds < 1:
        raise ValueError('Use a valid label and at least one round')
    hashes = {'before': sha256(baseline.read_bytes()).hexdigest(), 'after': sha256(current.read_bytes()).hexdigest()}
    if hashes['before'] == hashes['after']:
        raise ValueError('Identical inputs')
    runs = []
    mods = None
    resources = None
    for i, which in enumerate(('before', 'after', 'after', 'before') * rounds, 1):
        run_id = f'{label}-{i}-{which}'
        print('Benchmark', key, run_id, flush=True)
        args = [sys.executable, '-X', 'utf8', QA / 'packaged.py', version, loader,
                '--label', run_id, '--standalone', '--bench']
        if pack:
            args.append('--pack')
        if animation:
            args.extend(['--animation', animation])
            if shader:
                args.extend(['--shader', shader])
        if emf:
            args.extend(['--emf', emf])
        if which == 'before':
            args.extend(['--release', baseline])
        subprocess.run(args, check=True)
        result = json.loads((output / run_id / 'result.json').read_bytes())
        files = result['mods']
        release = baseline if which == 'before' else current
        if not result['passed'] or files.pop(release.name, None) != hashes[which]:
            raise ValueError('Missing expected jar or failed client ' + run_id)
        fixtures = {k: v for k, v in files.items() if not k.startswith('realcameratest-')}
        if mods is not None and fixtures != mods:
            raise ValueError('Companion mods changed during benchmark')
        mods = fixtures
        if animation:
            assets = {'animation': result['resource_sha256']}
            if shader:
                assets['shader'] = result['shader_sha256']
            if resources is not None and assets != resources:
                raise ValueError('Resource and shader packs changed during benchmark')
            resources = assets
        for window in result['timings_ms']:
            if window['n'] < 100 or window.get('cpu_ms', 0) <= 0 or window.get('allocated_bytes', 0) <= 0:
                raise ValueError('Invalid render-thread measurement')
            if abs(window['p50'] - 1000 / 30) < 0.1 and abs(window['n'] - 300) <= 2:
                raise ValueError('Window capped at 30 FPS. Check the inactivity limit and rerun the comparison.')
        runs.append(dict(which=which, label=run_id, timings_ms=result['timings_ms']))
    report = dict(target=key, jars=hashes, mods=mods, resources=resources, runs=runs, median=summarize(runs))
    (output / (label + '.json')).write_text(json.dumps(report, indent=2) + '\n', encoding='utf8')
    print(key, label, report['median'], flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('version')
    parser.add_argument('loader', choices=['fabric', 'forge', 'neoforge'])
    parser.add_argument('baseline', type=Path, help='A prior release for this game and loader')
    parser.add_argument('--label', default='benchmark')
    parser.add_argument('--pack', action='store_true')
    parser.add_argument('--animation', type=Path, help='Local Detailed Animations zip for an EMF and Iris profile')
    parser.add_argument('--shader', type=Path, help='Local shader pack, enabled for both builds')
    parser.add_argument('--emf', choices=['3.1', '3.1.1', '3.2.4'])
    parser.add_argument('--rounds', default=1, type=int)
    args = parser.parse_args()
    if (args.animation or args.emf) and not args.pack:
        parser.error('Use --pack for EMF and Iris')
    if args.shader and not args.animation:
        parser.error('Use --animation with --shader')
    compare(args.version, args.loader, args.baseline, args.label, args.pack, args.rounds,
            args.animation, args.shader, args.emf)
