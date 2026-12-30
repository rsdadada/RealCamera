"""Generate the version projects from the current checkout, build and check their release jars."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

from versions import DEVELOPMENT, TARGETS

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
BUILD = ROOT / 'build'
# Ordered from the development checkout towards older APIs. Patch files only
# describe a transition. Patch releases that share sources only need metadata.
PARENTS = {
    '26.4.1': None,
    '1.21.11': None,
    '1.21.10': '1.21.11',
    '1.21.9': '1.21.10',
    '1.21.3': '1.21.10',
    '1.21.5': '1.21.3',
    '1.21.2': '1.21.3',
    '1.21.1': '1.21.3',
    '1.20.6': '1.21.1',
    '1.20.5': '1.20.6',
    '1.20.1': '1.20.6',
    '1.19': '1.20.1',
    '1.19.1': '1.19',
}
LAYERS = {}
for version, parent in PARENTS.items():
    previous = LAYERS[parent] if parent else ()
    LAYERS[version] = previous if version in ('1.21.9', '1.21.2') else (*previous, version)

# Source renames that would otherwise duplicate imports throughout a patch.
RENAMES = {
    '1.21.10': (
        ('Identifier', 'ResourceLocation'),
        ('net.minecraft.client.renderer.rendertype.RenderType', 'net.minecraft.client.renderer.RenderType'),
    ),
    '1.20.6': (
        ('ResourceLocation.fromNamespaceAndPath(', 'new ResourceLocation('),
        ('ResourceLocation.parse(', 'new ResourceLocation('),
    ),
    '1.20.1': (
        ('org.jspecify.annotations.Nullable', 'org.jetbrains.annotations.Nullable'),
        ('org.jspecify.annotations.NonNull', 'org.jetbrains.annotations.NotNull'),
        ('@NonNull', '@NotNull'),
    ),
}

MODULES = ('common', 'fabric', 'neoforge', 'forge')
BUILD_FILES = ['build.gradle.kts', 'settings.gradle.kts', *(m + '/build.gradle.kts' for m in MODULES)]
TEXT = {'.java', '.kts', '.gradle', '.json', '.toml', '.cfg', '.accesswidener', '.mcmeta', '.properties', '.txt'}
STAMP = '.realcamera-generated.json'
BUILT = '.realcamera-built.json'


def copy_inputs(project, dest):
    for path in inputs(project):
        if path.name == 'gradle.properties':
            continue
        target = dest / path.relative_to(project)
        target.parent.mkdir(parents=True, exist_ok=True)
        data = path.read_bytes()
        if path.suffix in TEXT or path.name in ('gradlew', 'LICENSE'):
            data = data.replace(b'\r\n', b'\n')
        if path.name == 'gradlew.bat':
            data = data.replace(b'\r\n', b'\n').replace(b'\n', b'\r\n')
        target.write_bytes(data)
        if path.name == 'gradlew':
            target.chmod(0o755)


def base_sources(dest):
    copy_inputs(ROOT, dest)
    shutil.copyfile(dest / 'LICENSE', dest / 'common/src/main/resources/LICENSE')
    metadata(dest, DEVELOPMENT, encode=True)


def rename(dest, layer):
    if layer == '1.20.1':
        # The loader project changes name. Preserve the same binary icon.
        icon = dest / 'forge/src/main/resources/icon.png'
        icon.parent.mkdir(parents=True, exist_ok=True)
        (dest / 'neoforge/src/main/resources/icon.png').rename(icon)
    if layer not in RENAMES:
        return
    for path in dest.glob('*/src/**/*.java'):
        original = data = path.read_bytes()
        for old, new in RENAMES[layer]:
            data = data.replace(old.encode(), new.encode())
        if data != original:
            path.write_bytes(data)


def apply(dest, patch, candidate=None):
    # Do not let git apply discover or modify the enclosing checkout's index.
    env = dict(os.environ, GIT_CEILING_DIRECTORIES=str(dest.resolve().parent))
    subprocess.run(['git', '-c', 'core.autocrlf=false', 'apply', '--no-index', '--whitespace=nowarn',
                    str(candidate or HERE / 'patches' / (patch + '.patch'))], cwd=dest, env=env, check=True)


def metadata(project, version, encode=False):
    cfg = {'loader': 'neoforge'} if version == DEVELOPMENT else TARGETS[version]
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


def render(version, dest, candidates=None):
    base_sources(dest)
    for layer in LAYERS[version]:
        rename(dest, layer)
        apply(dest, layer, candidates.get(layer) if candidates else None)
    metadata(dest, version)
    props = (HERE / 'gradle.properties.in').read_text(encoding='utf-8-sig')
    (dest / 'gradle.properties').write_bytes(props.format(mc=version, **TARGETS[version]).encode())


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
