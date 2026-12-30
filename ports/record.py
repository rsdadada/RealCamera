"""Save source changes from one generated project as a reviewable port layer."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile

import build


def prepare_layer(version, directory, candidates):
    layers = build.LAYERS[version]
    if layers[-1] != version:
        raise ValueError(f'{version} shares sources with {layers[-1]}. Edit that project, or add a layer in build.py.')
    project = build.BUILD / 'ports' / version
    if not (project / build.STAMP).is_file():
        raise ValueError('Generate the project before recording it')
    with tempfile.TemporaryDirectory(dir=directory) as path:
        temp = Path(path)
        old, new = temp / 'old', temp / 'new'
        build.base_sources(old)
        for layer in layers[:-1]:
            build.rename(old, layer)
            build.apply(old, layer, candidates.get(layer))
        build.rename(old, version)
        build.copy_inputs(project, new)
        # Ranges are controlled exclusively by targets.json.
        build.metadata(new, version, encode=True)
        cmd = ['git', '-c', 'core.autocrlf=false', '-c', 'core.safecrlf=false', 'diff', '--no-index',
               '--binary', '--no-renames', '--no-prefix', 'old', 'new']
        result = subprocess.run(cmd, cwd=temp, capture_output=True,
                                env=dict(os.environ, GIT_CEILING_DIRECTORIES=str(temp.parent)))
        if result.returncode != 1 or not result.stdout:
            raise ValueError('No layer differences or git diff failed: ' + result.stderr.decode(errors='replace'))
        candidate = directory / (version + '.patch')
        candidate.write_bytes(result.stdout)
        build.apply(old, version, candidate)
        if build.fingerprints(old) != build.fingerprints(new):
            raise ValueError('Patch did not reproduce the edited files')
        candidates[version] = candidate


def record(versions):
    # Allow parent and child to be edited together, and check the entire chain
    # before replacing any of the patches.
    with tempfile.TemporaryDirectory(dir=build.BUILD) as directory:
        temp = Path(directory)
        candidates = {}
        for version in sorted(set(versions), key=lambda v: len(build.LAYERS[v])):
            prepare_layer(version, temp, candidates)
        for child, chain in build.LAYERS.items():
            if child in candidates or chain[-1] != child or not candidates.keys() & set(chain):
                continue
            target = temp / child
            build.render(child, target, candidates)
        for candidate in candidates.values():
            dest = build.HERE / 'patches' / candidate.name
            candidate.replace(dest)
            print('Updated', dest)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('versions', nargs='+', choices=list(build.TARGETS))
    record(parser.parse_args().versions)
