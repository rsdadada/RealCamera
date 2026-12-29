"""Generate the version projects from pinned Real Camera sources, build and check their release jars."""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
BUILD = ROOT / 'build'
TARGETS = json.loads((HERE / 'targets.json').read_text(encoding='utf8'))
# These are commits on 1.20.1, 1.21.1/dev, 26.1/dev and 26.4/dev, respectively.
BASES = {
    'legacy': 'e538403ed3eacf5a740b314873b8321897895f4a',
    'state': '86e56460004a0764853117e713bae615be9dc26f',
    'submit': '8b2a05bd58ae4cb42b9168a9a52ab90c0fb67fad',
    'latest': 'e401b1d8729ef263a07c5838e69b5af796d38645',
}
# The first patch in each family is against the pinned revision. Each subsequent
# patch is a delta against the previous layer, so shared fixes have a single home.
LAYERS = {
    '1.19':    ('legacy', '1.19'),
    '1.19.1':  ('legacy', '1.19', '1.19.1'),
    '1.20.5':  ('state',  '1.20.6', '1.20.5'),
    '1.20.6':  ('state',  '1.20.6'),
    '1.21.1':  ('state',  '1.21.1'),  # Historical EMF / Iris reproduction instance.
    '1.21.2':  ('state',  '1.21.3'),
    '1.21.3':  ('state',  '1.21.3'),
    '1.21.5':  ('state',  '1.21.3', '1.21.5'),
    '1.21.9':  ('submit', '1.21.11', '1.21.10'),
    '1.21.10': ('submit', '1.21.11', '1.21.10'),
    '1.21.11': ('submit', '1.21.11'),
    '26.4.1':  ('latest', '26.4.1'),
}
MODULES = ('common', 'fabric', 'neoforge', 'forge')
BUILD_FILES = ['build.gradle.kts', 'settings.gradle.kts', *(m + '/build.gradle.kts' for m in MODULES)]
TEXT = {'.java', '.kts', '.gradle', '.json', '.toml', '.cfg', '.accesswidener', '.mcmeta', '.properties', '.txt'}
STAMP = '.realcamera-generated.json'
BUILT = '.realcamera-built.json'


def archive(revision, paths, dest):
    cmd = ['git', 'archive', '--format=zip', revision, '--', *paths]
    result = subprocess.run(cmd, cwd=ROOT, capture_output=True)
    if result.returncode:
        raise RuntimeError('Missing base ' + revision + '. Use a full Git clone with all remote branches.\n'
                           + result.stderr.decode(errors='replace'))
    with zipfile.ZipFile(io.BytesIO(result.stdout)) as source:
        for name in source.namelist():
            if name.endswith('/'):
                continue
            path = dest / name
            path.parent.mkdir(parents=True, exist_ok=True)
            data = source.read(name)
            if path.suffix in TEXT or path.name in ('gradlew', 'LICENSE'):
                data = data.replace(b'\r\n', b'\n')
            if path.name == 'gradlew.bat':
                data = data.replace(b'\r\n', b'\n').replace(b'\n', b'\r\n')
            path.write_bytes(data)
            if path.name == 'gradlew':
                path.chmod(0o755)


def apply(dest, patch, candidate=None):
    # Do not let git apply discover or modify the enclosing checkout's index.
    env = dict(os.environ, GIT_CEILING_DIRECTORIES=str(dest.resolve().parent))
    subprocess.run(['git', '-c', 'core.autocrlf=false', 'apply', '--no-index', '--whitespace=nowarn',
                    str(candidate or HERE / 'patches' / (patch + '.patch'))], cwd=dest, env=env, check=True)


def base_sources(family, dest):
    loader = 'forge' if family == 'legacy' else 'neoforge'
    archive(BASES[family], [m + '/src' for m in ('common', 'fabric', loader)], dest)
    apply(dest, 'modmenu')
    if family != 'submit':
        apply(dest, 'uv-cache')


def metadata(project, version, encode=False):
    cfg = TARGETS[version]
    fabric = project / 'fabric/src/main/resources/fabric.mod.json'
    manifest = next((project / cfg['loader'] / 'src/main/resources/META-INF').glob('*mods.toml'))
    mc = '@MINECRAFT@' if encode else version
    cloth = '@CLOTH_RANGE@' if encode else cfg['cloth_range']
    loader = '@LOADER_RANGE@' if encode else cfg['loader_range']
    raw = fabric.read_text(encoding='utf8')
    raw, count = re.subn(r'("minecraft":\s*")[^"]+(")', rf'\g<1>{mc}\g<2>', raw)
    if count != 1:
        raise ValueError(fabric)
    fabric.write_bytes(raw.encode())
    raw = manifest.read_text(encoding='utf8')
    ranges = iter([loader, f'[{mc}]', cloth])
    raw, count = re.subn(r'(versionRange\s*=\s*")[^"]+(")', lambda m: m[1] + next(ranges) + m[2], raw)
    if count != 3:
        raise ValueError(manifest)
    if cfg['loader'] == 'forge':
        raw = re.sub(r'loaderVersion = ".*"', f'loaderVersion = "{loader}"', raw)
    manifest.write_bytes(raw.encode())


def shared_sources(version):
    submit = LAYERS[version][0] == 'submit'
    yield 'common/src/main/resources/LICENSE', (ROOT / 'LICENSE').read_bytes().replace(b'\r\n', b'\n')
    for path in sorted((HERE / 'tests').rglob('*.java')):
        if path.name == 'EMFCompatTest.java' and TARGETS[version]['java'] < 21:
            continue
        if path.name == 'DisableConfigTest.java' and submit:
            continue
        if path.name == 'LegacyBindingTest.java' and not submit:
            continue
        name = 'common/src/test/java/com/xtracr/realcamera/' + path.relative_to(HERE / 'tests').as_posix()
        yield name, path.read_bytes()
    if TARGETS[version]['java'] < 21:
        return
    yield ('common/src/irisApi/java/net/irisshaders/iris/mixin/LevelRendererAccessor.java',
           (HERE / 'compileOnly/LevelRendererAccessor.java').read_bytes())
    # Iris passes the camera render state separately from 1.21.9 onwards.
    state = tuple(map(int, version.split('.'))) >= (1, 21, 9)
    package = 'net.minecraft.client.renderer.state.' + ('level.' if TARGETS[version]['java'] == 25 else '')
    for path in sorted((HERE / 'shared').rglob('*.java*')):
        name = 'common/src/main/java/com/xtracr/realcamera/' + path.relative_to(HERE / 'shared').as_posix()
        source = path.read_text(encoding='utf-8-sig')
        source = source.replace('@STATE_IMPORT@', f'import {package}CameraRenderState;\n' if state else '')
        source = source.replace('@STATE_PARAM@', ', CameraRenderState state' if state else '')
        source = source.replace('@STATE_ARG@', ', state' if state else '')
        yield name.removesuffix('.in'), source.encode()


def render(version, dest):
    cfg = TARGETS[version]
    family, *patches = LAYERS[version]
    base_sources(family, dest)
    for patch in patches:
        apply(dest, patch)
    for name, data in shared_sources(version):
        output = dest / name
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_bytes(data)
    metadata(dest, version)
    archive(BASES['latest'], ['gradle/wrapper', 'gradlew', 'gradlew.bat', 'LICENSE',
                              *(p for p in BUILD_FILES if not p.startswith('forge/'))], dest)
    if cfg['java'] < 25:
        apply(dest, 'remap')
    if cfg['loader'] == 'forge':
        apply(dest, 'forge')
    if version == '1.20.5':
        apply(dest, 'neo205')
    with (dest / 'common/build.gradle.kts').open('ab') as file:
        if cfg['java'] >= 21:
            file.write((HERE / 'compileOnly/iris.gradle.kts').read_bytes())
        file.write((HERE / 'tests' / 'junit.gradle.kts').read_bytes())
    props = (HERE / 'gradle.properties.in').read_text(encoding='utf-8-sig')
    (dest / 'gradle.properties').write_bytes(props.format(mc=version, **cfg).encode())


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def inputs(project):
    for module in MODULES:
        for path in (project / module / 'src').rglob('*'):
            if path.is_file():
                yield path
    for name in [*BUILD_FILES, 'gradle.properties', 'gradlew', 'gradlew.bat', 'LICENSE',
                 'gradle/wrapper/gradle-wrapper.jar', 'gradle/wrapper/gradle-wrapper.properties']:
        if (project / name).is_file():
            yield project / name


def fingerprints(project):
    return {file.relative_to(project).as_posix(): digest(file) for file in inputs(project)}


def generate(version, check=False):
    out = BUILD / 'ports' / version
    if out.resolve() != out.absolute():
        raise ValueError('Refusing to overwrite a redirected directory: ' + str(out))
    BUILD.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=BUILD, prefix='render-') as path:
        temp = Path(path)
        render(version, temp)
        new = fingerprints(temp)
        current = fingerprints(out)
        stamp = out / STAMP
        last = json.loads(stamp.read_text(encoding='utf8')) if stamp.is_file() else {}
        differences = sorted(k for k in current.keys() | new.keys() if current.get(k) != new.get(k))
        if check and differences:
            raise ValueError(f'{version} generated inputs do not match: {differences}')
        if not check:
            modified = [k for k in differences if current.get(k) != last.get(k)]
            if modified:
                raise ValueError(f'{version} has local edits. Keep a copy or record them in ports/patches: {modified}')
            for name in differences:
                dst = out / name
                if dst.resolve() != dst.absolute():
                    raise ValueError(dst)
                if name in new:
                    dst.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copy2(temp / name, dst)
                else:
                    dst.unlink()
            stamp.write_text(json.dumps(new, sort_keys=True, indent=2) + '\n', encoding='utf8')
    return out


def versions_for(requested):
    if requested == ['all']:
        return [v for v, cfg in TARGETS.items() if not cfg.get('control')]
    for version in requested:
        if version not in TARGETS:
            raise ValueError('Unknown version ' + version)
    return list(dict.fromkeys(requested))


def verify_build(project, check=True):
    from verify import verify
    jars = verify(project, TARGETS[project.name])
    receipt = project / BUILT
    inputs_hash = hashlib.sha256(json.dumps(fingerprints(project), sort_keys=True).encode()).hexdigest()
    data = {'inputs': inputs_hash, 'jars': {p.name: h for p, h in jars.items()}}
    if check:
        if not receipt.is_file() or json.loads(receipt.read_bytes()) != data:
            raise ValueError(f'{project.name}: stale build. Rebuild with ports/build.py before packaging.')
    else:
        receipt.write_text(json.dumps(data, indent=2) + '\n', encoding='utf8')
    return jars


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('versions', nargs='+', help='One or more exact Minecraft versions, or all')
    action = parser.add_mutually_exclusive_group()
    action.add_argument('--prepare', action='store_true', help='Only generate the Gradle projects')
    action.add_argument('--check', action='store_true', help='Verify generated projects and existing artifacts')
    args = parser.parse_args()
    try:
        versions = versions_for(args.versions)
    except ValueError as error:
        parser.error(str(error))
    for version in versions:
        print(f'== Minecraft {version} ==', flush=True)
        project = generate(version, args.check)
        if version == '1.20.5' and not args.check:
            import neo205
            neo205.prepare(BUILD)
        if args.prepare:
            continue
        if not args.check:
            wrapper = '.\\gradlew.bat' if os.name == 'nt' else './gradlew'
            subprocess.run([wrapper, 'build', '--console=plain', '--max-workers=3'], cwd=project, check=True)
        verify_build(project, check=args.check)


if __name__ == '__main__':
    main()
