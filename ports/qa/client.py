"""Run the port in a real graphical Minecraft client, isolated from the user's game."""
from pathlib import Path
import argparse
from contextlib import contextmanager
import json
import os
import re
import shutil
import subprocess
import sys
import time

QA = Path(__file__).resolve().parent
ROOT = QA.parents[1]
BUILD = ROOT / 'build'
PACKAGE = Path('common/src/main/java/com/xtracr/realcamera')
sys.path.insert(0, str(QA.parent))
from versions import DEVELOPMENT, DEV_TARGET, TARGETS as PORTS

TARGETS = {DEVELOPMENT: DEV_TARGET, **PORTS}


def built_project(version):
    if version not in TARGETS:
        raise ValueError(version)
    return ROOT if version == DEVELOPMENT else BUILD / 'ports' / version


def adapter(version, cloth):
    mc = tuple(map(int, version.split('.')))
    latest = mc >= (26, 4)
    new = mc >= (1, 21, 11)
    settings = 'new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT'
    if mc < (26,):
        rules = 'net.minecraft.world.level.gamerules.GameRules' if new else 'GameRules'
        features = 'WorldDataConfiguration.DEFAULT.enabledFeatures()' if mc >= (1, 21, 2) else ''
        settings = f'false, Difficulty.PEACEFUL, true, new {rules}({features}), WorldDataConfiguration.DEFAULT'
    symbols = {
        "READY": "game.isGameLoadFinished()" if new else "game.getOverlay() == null",
        "SCREEN": "gui.screen()" if latest else "screen",
        "SET_SCREEN": "gui.setScreen" if latest else "setScreen",
        "CAMERA": ("mainCamera()" if latest else "getMainCamera()") + (".position()" if new else ".getPosition()"),
        "PITCH": ("mainCamera()" if latest else "getMainCamera()") + (".xRot()" if new else ".getXRot()"),
        "RENDER_TARGET": "gameRenderer.mainRenderTarget()" if latest else "getMainRenderTarget()",
        "SCALE": "1," if mc >= (1, 21, 9) else "",
        "PRESS": ("new net.minecraft.client.input.KeyEvent(257, 0, 0, false)" if latest else
                  "new net.minecraft.client.input.KeyEvent(257, 0, 0)" if mc >= (1, 21, 9) else ""),
        "SETTINGS": settings,
        "CONFIG": "ConfigScreen.create(null)" if cloth else "null"
    }
    text = (QA / "GameAdapter.java.in").read_text(encoding='utf8')
    for key, code in symbols.items():
        text = text.replace('@' + key + '@', code)
    if mc < (1, 20):
        text = text.replace('net.minecraft.core.registries.Registries', 'net.minecraft.core.Registry')
        text = text.replace('net.minecraft.world.level.levelgen.WorldOptions', 'net.minecraft.core.RegistryAccess')
        text = text.replace('WorldDataConfiguration.DEFAULT', 'DataPackConfig.DEFAULT')
        text = text.replace('openWorld(name, () -> game.stop())', 'loadLevel(new TitleScreen(), name)')
        text = text.split('        game.createWorldOpenFlows().createFreshLevel(')[0] + """        var registries = RegistryAccess.builtinCopy();
        var flat = registries.registryOrThrow(Registry.WORLD_PRESET_REGISTRY).getOrThrow(WorldPresets.FLAT);
        game.createWorldOpenFlows().createFreshLevel(name, settings, registries,
                flat.createWorldGenSettings(312345L, false, false));
    }
}
"""
    elif mc < (1, 21, 2):
        text = text.replace('provider.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(',
                            'provider.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(')
    if mc == (1, 20, 1):
        text = text.replace('openWorld(name, () -> game.stop())', 'loadLevel(new TitleScreen(), name)')
        text = text.replace('.createWorldDimensions(), new TitleScreen())', '.createWorldDimensions())')
    return text


@contextmanager
def single_client():
    """Run clients in series so another test never steals focus or GPU time."""
    BUILD.mkdir(exist_ok=True)
    with (BUILD / 'client.lock').open('a+b') as handle:
        if os.name == 'nt':
            import msvcrt
            handle.seek(0)
            while True:
                try:
                    msvcrt.locking(handle.fileno(), msvcrt.LK_NBLCK, 1)
                    break
                except OSError:
                    time.sleep(0.15)
        else:
            import fcntl
            fcntl.flock(handle.fileno(), fcntl.LOCK_EX)
        yield


def prepare(version, cloth=True, suite='qa'):
    src = built_project(version)
    dest = BUILD / suite / version
    if not src.is_dir() or dest.resolve().parent != (BUILD / suite).resolve():
        raise ValueError(version)
    loaders = ['fabric', 'forge' if (src / 'forge/src').exists() else 'neoforge']
    dest.mkdir(parents=True, exist_ok=True)
    for sub in ['common', *loaders]:
        target = dest / sub
        if (target / 'src').exists():
            if (target / 'src').resolve().parent != target.absolute():
                raise ValueError(target)
            shutil.rmtree(target / 'src')
        shutil.copytree(src / sub / 'src', target / 'src')
        shutil.copy(src / sub / 'build.gradle.kts', target)
        if sub == 'common':
            continue
        run = target / 'run/qa'
        run.mkdir(parents=True, exist_ok=True)
        (run / '.realcamera-test').touch()
        (run / 'options.txt').write_text("""enableVsync:false
renderDistance:4
simulationDistance:5
graphicsMode:0
maxFps:260
inactivityFpsLimit:"minimized"
pauseOnLostFocus:false
guiScale:2
onboardAccessibility:false
skipMultiplayerWarning:true
tutorialStep:none
soundCategory_music:0.0
soundCategory_master:0.0
""", encoding='utf8')
    for name in ['gradlew', 'gradlew.bat', 'build.gradle.kts', 'settings.gradle.kts', 'gradle.properties']:
        shutil.copy(src / name, dest)
    shutil.copytree(src / 'gradle', dest / 'gradle', dirs_exist_ok=True)
    java = dest / PACKAGE
    (java / 'qa').mkdir(exist_ok=True)
    shutil.copy(QA / 'ClientProbe.java', java / 'qa')
    shutil.copy(QA / 'ClientProbeMixin.java', java / 'mixin')
    (java / 'qa/GameAdapter.java').write_text(adapter(version, cloth), encoding='utf8')
    cfg = dest / 'common/src/main/resources/realcamera-common.mixins.json'
    data = json.loads(cfg.read_text(encoding='utf8'))
    data['client'].append('ClientProbeMixin')
    cfg.write_text(json.dumps(data, indent=2), encoding='utf8')
    return dest


def run(version, loader, label='test', project=None, task=None):
    if not re.fullmatch(r'[A-Za-z0-9_.-]+', label):
        raise ValueError(label)
    project = project or prepare(version)
    task = task or f':{loader}:run' + ('' if loader == 'fabric' else loader.capitalize()) + 'Client'
    log = BUILD / f'{version}-{loader}-{label}.log'
    env = os.environ.copy()
    cache = Path(env.get('GRADLE_USER_HOME', Path.home() / '.gradle')) / 'caches/fabric-loom'
    info = cache / version / 'mojang_minecraft_info.json'
    if info.is_file():
        default = Path(env.get('APPDATA', Path.home())) / '.minecraft/assets'
        assets = Path(env.get('RC_ASSETS', default)).resolve()
        index = json.loads(info.read_text(encoding='utf8'))['assets']
        if not (assets / 'indexes' / f'{index}.json').exists():
            assets = BUILD / 'qa-assets'
        if (assets / 'indexes' / f'{index}.json').exists():
            env.update(RC_ASSETS=assets.as_posix(), RC_INDEX=index)
        else:
            env.pop('RC_ASSETS', None)
            env.pop('RC_INDEX', None)
    cmd = ['.\\gradlew.bat' if os.name == 'nt' else './gradlew', task, '-I', str(QA / 'client.init.gradle'),
           '--console=plain', '--max-workers=3']
    print(version, loader, log, flush=True)
    with log.open('wb') as output:
        status = subprocess.run(cmd, cwd=project, env=env, stdout=output, stderr=subprocess.STDOUT)
    lines = log.read_text(encoding='utf8', errors='replace').splitlines()
    passed = status.returncode == 0 and any('RC_TEST PASS' in line for line in lines)
    print('\n'.join(line for line in lines if 'RC_TEST' in line)[-1500:] if passed else '\n'.join(lines[-30:]))
    return passed


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('version')
    parser.add_argument('loader', choices=('fabric', 'neoforge', 'forge'))
    parser.add_argument('--label', default='test')
    args = parser.parse_args()
    with single_client():
        sys.exit(0 if run(args.version, args.loader, args.label) else 1)
