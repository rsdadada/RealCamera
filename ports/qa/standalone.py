"""Exercise Forge and NeoForge release jars with the official client launch targets (Windows x64)."""
from hashlib import sha1, sha256
import json
import os
from pathlib import Path
import re
import subprocess
from urllib.request import urlopen
from zipfile import ZipFile, ZIP_DEFLATED

from client import BUILD, PACKAGE

GRADLE = Path(os.environ.get('GRADLE_USER_HOME', Path.home() / '.gradle')) / 'caches'
CACHE = GRADLE / 'modules-2/files-2.1'
INSTALLERS = json.loads((Path(__file__).parent / 'installers.json').read_bytes())


def runtime(level):
    if os.name != 'nt':
        raise ValueError('The standalone launcher currently requires Windows x64')
    key = f'JAVA{level}_HOME'
    if key in os.environ:
        return Path(os.environ[key]) / 'bin/java.exe'
    system = Path('C:/Program Files/Java') / f'jdk-{level}/bin/java.exe'
    if system.is_file():
        return system
    return next(Path('C:/Program Files/Eclipse Adoptium').glob(f'jdk-{level}*/bin/java.exe'))


def install(mc, coord, loader, home, java):
    installer_hash = INSTALLERS[coord]
    if loader == 'forge':
        version = mc + '-forge-' + coord.split('-')[1]
        base = 'https://maven.minecraftforge.net/net/minecraftforge/forge'
    else:
        version = 'neoforge-' + coord
        base = 'https://maven.neoforged.net/releases/net/neoforged/neoforge'
    profile = home / 'versions' / version / (version + '.json')
    if home.resolve() != home.absolute():
        raise ValueError(home)
    if not profile.is_file():
        home.mkdir(parents=True, exist_ok=True)
        installer = home / (loader + '-' + coord + '-installer.jar')
        if not installer.exists():
            with urlopen(f'{base}/{coord}/{installer.name}', timeout=60) as r:
                installer.write_bytes(r.read())
        if sha256(installer.read_bytes()).hexdigest() != installer_hash:
            raise ValueError(installer)
        cache = GRADLE / 'fabric-loom' / mc
        meta = (cache / 'mojang_minecraft_info.json').read_bytes()
        data = (cache / 'minecraft-client.jar').read_bytes()
        if sha1(data).hexdigest() != json.loads(meta)['downloads']['client']['sha1']:
            raise ValueError('Cached game jar does not match its manifest')
        dest = home / 'versions' / mc
        dest.mkdir(parents=True, exist_ok=True)
        (dest / (mc + '.json')).write_bytes(meta)
        (dest / (mc + '.jar')).write_bytes(data)
        launcher = home / 'launcher_profiles.json'
        if not launcher.exists():
            launcher.write_text('{"profiles":{},"settings":{}}')
        with (home / (mc + '-install.log')).open('wb') as log:
            subprocess.run([java, '-Djava.awt.headless=true', '-Xmx1800m', '-XX:ActiveProcessorCount=4', '-jar', installer, '--installClient', home],
                           cwd=home, stdout=log, stderr=subprocess.STDOUT, timeout=360, check=True)
    return json.loads(profile.read_text(encoding='utf8'))


def classpath(game, forge, home):
    entries = set()
    for entry in [*forge['libraries'], *game['libraries']]:
        if 'rules' in entry and not any(r.get('os', {}).get('name') == 'windows' for r in entry['rules']):
            continue
        group, artifact, version, *extra = entry['name'].split(':')
        key = (group, artifact, *extra)
        if key in entries or 'natives-windows-x86' in extra or 'natives-windows-arm64' in extra:
            continue
        entries.add(key)
        meta = entry['downloads']['artifact']
        rel = Path(meta['path'])
        candidates = [home / 'libraries' / rel, Path(os.environ['APPDATA']) / '.minecraft/libraries' / rel,
                      *(CACHE / group / artifact / version).glob('*/' + rel.name)]
        for path in candidates:
            if path.is_file() and sha1(path.read_bytes()).hexdigest() == meta['sha1']:
                yield path.as_posix()
                break
        else:
            raise FileNotFoundError(rel)


def forge_driver(project, mixins, cfg):
    package = project / PACKAGE.parent / 'rcprobe'
    (package / 'Driver.java').write_text('''package com.xtracr.rcprobe;
@net.minecraftforge.fml.common.Mod("realcameratest")
public class Driver {}
''', encoding='utf8')
    out = project / 'forge/build'
    with (project / 'driver-build.log').open('wb') as log:
        subprocess.run(['.\\gradlew.bat', ':forge:build', '--console=plain', '--max-workers=3'],
                       cwd=project, stdout=log, stderr=subprocess.STDOUT, check=True)
    mod = out / 'libs' / f"realcamera-{project.name}-forge-{cfg['mod']}.jar"
    test = out / 'realcamera-test-driver.jar'
    mixins['refmap'] = 'rcprobe.refmap.json'
    with ZipFile(mod) as src, ZipFile(test, 'w', compression=ZIP_DEFLATED) as dest:
        for name in src.namelist():
            if name.startswith('com/xtracr/rcprobe/') and name.endswith('.class'):
                dest.writestr(name, src.read(name))
        refmap = json.loads(src.read('realcamera.refmap.json'))
        for section in [refmap['mappings'], *refmap.get('data', {}).values()]:
            for k in list(section):
                if not k.startswith('com/xtracr/rcprobe/'):
                    del section[k]
        if not refmap['mappings']:
            raise ValueError('Missing reobfuscated test driver refmap')
        dest.writestr('rcprobe.refmap.json', json.dumps(refmap))
        dest.writestr('rcprobe.mixins.json', json.dumps(mixins))
        dest.writestr('META-INF/MANIFEST.MF', 'Manifest-Version: 1.0\r\nMixinConfigs: rcprobe.mixins.json\r\n\r\n')
        dest.writestr('META-INF/mods.toml', '''modLoader="javafml"
loaderVersion="[41,)"
license="MIT"
[[mods]]
modId="realcameratest"
version="1.0.0"
displayName="Real Camera test driver"
''')
    return test


def neoforge_driver(project):
    with (project / 'driver-build.log').open('wb') as log:
        subprocess.run(['.\\gradlew.bat', ':neoforge:jar', '--console=plain', '--max-workers=3'],
                       cwd=project, stdout=log, stderr=subprocess.STDOUT, check=True)
    driver, = [p for p in (project / 'neoforge/build/libs').glob('realcameratest-*.jar')
               if not p.name.endswith('-sources.jar')]
    with ZipFile(driver) as jar:
        if any(n.startswith('com/xtracr/realcamera/') for n in jar.namelist()):
            raise ValueError('Driver includes mod code')
    return driver


def launch(project, label, cfg):
    if not re.fullmatch(r'[\w.-]+', label):
        raise ValueError(label)
    mc = project.name
    game = json.loads((GRADLE / 'fabric-loom' / mc / 'mojang_minecraft_info.json').read_bytes())
    loader = cfg['loader']
    home = BUILD / ('legacy-game' if loader == 'forge' else 'neo-game')
    java = runtime(cfg['java'])
    forge = install(mc, cfg['loader_version'], loader, home, java)
    instance = project / loader / 'run/qa'
    assets = Path(os.environ.get('RC_ASSETS', Path(os.environ['APPDATA']) / '.minecraft/assets'))
    if not (assets / 'indexes' / (game['assets'] + '.json')).is_file():
        assets = BUILD / 'qa-assets'
    if not (assets / 'indexes' / (game['assets'] + '.json')).is_file():
        raise FileNotFoundError('Local Minecraft assets for ' + game['assets'])
    args = ['-Xmx2400m', '-XX:ActiveProcessorCount=6', '-Dfile.encoding=UTF-8']
    if cfg['java'] == 25:
        args.append('--enable-native-access=ALL-UNNAMED')
    for arg in forge['arguments'].get('jvm', []):
        args.append(arg.replace('$' + '{library_directory}', (home / 'libraries').as_posix())
                    .replace('$' + '{classpath_separator}', os.pathsep).replace('$' + '{version_name}', forge['id']))
    args += ['-cp', os.pathsep.join(classpath(game, forge, home)), forge['mainClass'], *forge['arguments']['game'],
             '--username', 'RCProbe', '--version', forge['id'], '--gameDir', instance.as_posix(), '--accessToken', '0',
             '--assetsDir', assets.as_posix(), '--assetIndex', game['assets'], '--width', '960', '--height', '540']
    config = project / 'standalone-args.txt'
    config.write_text('\n'.join(json.dumps(s, ensure_ascii=False) for s in args), encoding='utf8')
    log = BUILD / f'{mc}-{loader}-{label}.log'
    with log.open('wb') as output:
        status = subprocess.run([java, '@' + str(config)], cwd=instance, stdout=output, stderr=subprocess.STDOUT)
        if status.returncode:
            output.write(f'\nClient exited with code {status.returncode} (0x{status.returncode & 0xffffffff:08X})\n'.encode())
    lines = log.read_text(encoding='utf8', errors='replace').splitlines()
    print('\n'.join(lines[-8:]))
    return status.returncode == 0 and any('RC_TEST PASS' in line for line in lines)
