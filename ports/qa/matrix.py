"""Run the isolated release clients, one at a time. Requires an interactive desktop."""
import argparse
from hashlib import sha256
import json
import subprocess
import sys

from client import BUILD, QA
from checks import LOCK, OPTIONAL, PROFILES, check_run

TARGETS = json.loads((QA.parent / 'targets.json').read_bytes())


def complete(key, label, jar):
    version, loader = key.split('-')
    try:
        check_run(version, loader, label, jar, sha256(jar.read_bytes()).hexdigest())
    except (ValueError, KeyError, FileNotFoundError):
        return False
    return True


def run(versions, profiles, resume, selected):
    failed = []
    for version in versions:
        cfg = TARGETS[version]
        for loader in ('fabric', cfg['loader']):
            if selected and loader != selected:
                continue
            key = f'{version}-{loader}'
            jar = BUILD / 'ports' / version / loader / 'build/libs' / f"realcamera-{key}-{cfg['mod']}.jar"
            if not jar.exists():
                raise FileNotFoundError(jar)
            for label in profiles:
                if label == 'menu' and loader != 'fabric':
                    continue
                if label in ('first-person', 'freecam') and OPTIONAL[label] not in LOCK['profiles'].get(key, {}):
                    continue
                if resume and complete(key, label, jar):
                    print('Already tested', key, label, flush=True)
                    continue
                print('Testing', key, label, flush=True)
                cmd = [sys.executable, '-X', 'utf8', QA / 'packaged.py', version, loader,
                       '--standalone', '--label', label, *PROFILES[label]]
                if subprocess.run(cmd).returncode or not complete(key, label, jar):
                    failed.append((key, label))
                    print('FAILED', key, label, flush=True)
                else:
                    print('PASSED', key, label, flush=True)
    return failed


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('versions', nargs='+', choices=[*TARGETS, 'all'])
    parser.add_argument('--profile', action='append', choices=PROFILES, help='Repeat for multiple profiles')
    parser.add_argument('--loader', choices=['fabric', 'forge', 'neoforge'])
    parser.add_argument('--resume', action='store_true', help='Skip passing runs on the same jar and profile')
    args = parser.parse_args()
    versions = args.versions
    if versions == ['all']:
        versions = [v for v, cfg in reversed(TARGETS.items()) if not cfg.get('control')]
    elif 'all' in versions:
        parser.error('Use "all" by itself')
    failures = run(versions, args.profile or ['minimal', 'mods'], args.resume, args.loader)
    if failures:
        sys.exit(f'Failed client runs: {failures}')
