"""Test an unmodified Real Camera release with a separate, local-only probe."""
from pathlib import Path
import argparse
import json
import os
import re
import shutil
import sys
from zipfile import ZipFile

from client import BUILD, QA, TARGETS, built_project, PACKAGE, prepare, run, single_client
from evidence import record
from mods import LOCK, resolve


def dependencies(project, loader, cloth, menu_only=False):
    props = dict(line.split('=', 1) for line in (project / 'gradle.properties').read_text(encoding='utf-8-sig').splitlines()
                 if '=' in line and not line.startswith('#'))
    cache = Path(os.environ.get('GRADLE_USER_HOME', Path.home() / '.gradle')) / 'caches/modules-2/files-2.1'
    artifacts = []
    if loader == 'fabric':
        # The 1.19/1.19.1 Maven JAR is only an aggregator. Players use the full
        # publication containing the nested API modules, including WorldRenderEvents.
        if project.name in ('1.19', '1.19.1'):
            yield from resolve(project.name + '-api')
        else:
            artifacts.append(('net.fabricmc.fabric-api', 'fabric-api', 'fabric_api_version'))
        if cloth or menu_only:
            artifacts.append(('com.terraformersmc', 'modmenu', 'modmenu_version'))
    if cloth:
        artifacts.append(('me.shedaniel.cloth', 'cloth-config-' + loader, 'cloth_config_version'))
    for group, artifact, key in artifacts:
        v = props[key]
        for path in (cache / group / artifact / v).glob('*/*.jar'):
            if path.name in (f'{artifact}-{v}.jar', f'{artifact}-{v}-{loader}.jar'):
                yield path
                break
        else:
            raise FileNotFoundError(f'{group}:{artifact}:{v} (build the target first)')


def driver(project, java_version, title):
    java = project / PACKAGE
    probe = java.parent / 'rcprobe'
    (probe / 'mixin').mkdir(parents=True)
    for file in ['qa/ClientProbe.java', 'qa/GameAdapter.java', 'mixin/ClientProbeMixin.java']:
        source = java / file
        s = source.read_text(encoding='utf-8-sig').replace('com.xtracr.realcamera.qa', 'com.xtracr.rcprobe')
        s = s.replace('package com.xtracr.realcamera.mixin;', 'package com.xtracr.rcprobe.mixin;')
        dest = probe / ('mixin' if file.startswith('mixin') else '') / source.name
        dest.write_text(s.replace('Development client', title), encoding='utf8')
        source.unlink()
    return {'required': True, 'minVersion': '0.8.5', 'package': 'com.xtracr.rcprobe.mixin',
            'compatibilityLevel': f'JAVA_{java_version}', 'client': ['ClientProbeMixin'],
            'injectors': {'defaultRequire': 1}}


def fabric(project, mixins, java_version, control=False):
    module = project / 'fabric'
    meta = module / 'driver'
    meta.mkdir(exist_ok=True)
    (meta / 'fabric.mod.json').write_text(json.dumps({
        'schemaVersion': 1, 'id': 'realcameratest', 'version': '1.0.0', 'name': 'Real Camera test driver',
        'environment': 'client', 'mixins': ['rcprobe.mixins.json'], 'depends': {} if control else {'realcamera': '*'}
    }), encoding='utf8')
    (meta / 'rcprobe.mixins.json').write_text(json.dumps(mixins), encoding='utf8')
    with (module / 'build.gradle.kts').open('a', encoding='utf8') as f:
        source = (QA / 'production.gradle.kts.in').read_text(encoding='utf-8-sig')
        f.write('\n' + source.replace('@JAR@', 'jar' if java_version >= 25 else 'remapJar'))
    return ':fabric:testRelease'


def neoforge(project, mixins, release, cloth):
    """Compile only the driver as an exploded mod, leaving Real Camera in the mods folder."""
    module = project / 'neoforge'
    # Match a normal player's runtime. The extra validation wrapper used in
    # NeoForge dev runs cannot be cast to the OpenGL device expected by Iris.
    config = module / 'run/qa/config/neoforge-client.toml'
    if project.name in ('1.21.9', '1.21.10', '1.21.11', '26.1.2', '26.4.1'):
        config.parent.mkdir(exist_ok=True)
        config.write_text('enableB3DValidationLayer = false\n', encoding='utf8')
    driver_src = module / 'src/main/java/com/xtracr/rcprobe'
    resources = module / 'src/main/resources'
    shutil.rmtree(module / 'src')
    shutil.copytree(project / PACKAGE.parent / 'rcprobe', driver_src)
    (driver_src / 'Driver.java').write_text('''package com.xtracr.rcprobe;
@net.neoforged.fml.common.Mod("realcameratest")
public class Driver {}
''', encoding='utf8')
    (resources / 'META-INF').mkdir(parents=True)
    (resources / 'META-INF/neoforge.mods.toml').write_text('''modLoader="javafml"
loaderVersion="[2,)"
license="MIT"
[[mods]]
modId="realcameratest"
version="1.0.0"
displayName="Real Camera test driver"
[[mixins]]
config="rcprobe.mixins.json"
''', encoding='utf8')
    (resources / 'rcprobe.mixins.json').write_text(json.dumps(mixins), encoding='utf8')
    script = module / 'build.gradle.kts'
    code = script.read_text(encoding='utf8')
    code = re.sub(r'^val modId = .*', 'val modId = "realcameratest"', code, flags=re.M)
    code = re.sub(r'^\s*(?:sourceSet|from)\(commonProject[^\n]+\n', '\n', code, flags=re.M)
    code = code.replace(' + commonProject.sourceSets.main.get().output.files', '')
    shutil.copyfile(release, module / 'qa-compile.jar')
    code = re.sub(r'implementation\(commonProject.*', 'compileOnly(files("qa-compile.jar"))', code)
    if not cloth:
        code = re.sub(r'^\s*runtimeOnly\("me.shedaniel.cloth:.*', '', code, flags=re.M)
    else:
        # The standalone launcher reads the same Cloth jar from Gradle's cache.
        # Building :neoforge:jar alone would leave runtimeOnly unresolved.
        code += '''
val qaCloth by configurations.creating { isTransitive = false }
dependencies {
    qaCloth("me.shedaniel.cloth:cloth-config-neoforge:$clothConfigVersion")
}
tasks.jar { inputs.files(qaCloth) }
'''
    script.write_text(code, encoding='utf8')
    return ':neoforge:runNeoforgeClient'


def stage_animation(project, loader, resource, shader, benchmark):
    game = project / loader / 'run/qa'
    (game / 'resourcepacks').mkdir(exist_ok=True)
    (game / 'shaderpacks').mkdir(exist_ok=True)
    (game / 'config').mkdir(exist_ok=True)
    pack = game / 'resourcepacks/rc-animation.zip'
    with ZipFile(resource) as source:
        metadata = json.loads(source.read('pack.mcmeta'))
        info = metadata['pack']
        # Carry the original declared range forward in the disposable copy.
        # 1.21.9+ rejects older metadata spanning format 65 without both fields.
        if tuple(map(int, project.name.split('.'))) >= (1, 21, 9) and 'min_format' not in info:
            formats = info['supported_formats']
            info['min_format'] = formats['min_inclusive']
            info['max_format'] = formats['max_inclusive']
            with ZipFile(pack, 'w') as target:
                for item in source.infolist():
                    data = json.dumps(metadata).encode() if item.filename == 'pack.mcmeta' else source.read(item)
                    target.writestr(item, data)
        else:
            shutil.copyfile(resource, pack)
    options = game / 'options.txt'
    text = options.read_text(encoding='utf8')
    if not benchmark:
        text = text.replace('maxFps:260', 'maxFps:120')
    options.write_text(text + 'resourcePacks:["vanilla","file/rc-animation.zip"]\n', encoding='utf8')
    properties = game / 'config/iris.properties'
    if shader:
        shutil.copyfile(shader, game / 'shaderpacks/rc-shader.zip')
        properties.write_text("enableShaders=true\nshaderPack=rc-shader.zip\n", encoding='utf8')
    else:
        properties.write_text("enableShaders=false\nshaderPack=\n", encoding='utf8')


def flight(project, mixins, shader, baseline, third_only):
    test = project / PACKAGE.parent / 'rcprobe'
    code = (QA / 'FlightProbe.java').read_text(encoding='utf-8-sig')
    if baseline:
        code = code.replace('CONTROL = false', 'CONTROL = true')
    if third_only:
        code = code.replace('THIRD_ONLY = false', 'THIRD_ONLY = true')
    if shader:
        code = code.replace('SHADERS = false', 'SHADERS = true')
        shutil.copyfile(QA / 'FlightShadowMixin.java', test / 'mixin/FlightShadowMixin.java')
        mixins['client'].append('FlightShadowMixin')
    (test / 'FlightProbe.java').write_text(code, encoding='utf8')
    for name in ['FlightPartMixin'] if third_only else ['FlightSampleMixin', 'FlightPartMixin']:
        shutil.copyfile(QA / (name + '.java'), test / 'mixin' / (name + '.java'))
        mixins['client'].append(name)
    if not third_only:
        probe = test / 'ClientProbe.java'
        code = probe.read_text(encoding='utf8')
        code = code.replace('step(game, now);', 'if (phase == 1) FlightProbe.step(game, now); else step(game, now);')
        probe.write_text(code, encoding='utf8')


def main(args):
    version = args.version
    loader = args.loader
    if not re.fullmatch(r'[A-Za-z0-9_-][A-Za-z0-9_.-]*', args.label):
        raise ValueError(args.label)
    if args.ysm_legacy and not ((args.ysm_test or args.ysm_reopen) and version == '1.20.1' and loader == 'forge'):
        raise ValueError('--ysm-legacy requires a YSM test on 1.20.1 Forge')
    resource = args.flight or args.animation
    menu_only = args.menu_only
    control = args.control
    if control and (args.release or args.bench or menu_only or args.ysm_test or args.ysm_reopen):
        raise ValueError('Control runs cannot include a Real Camera release, benchmark or menu test')
    if menu_only and loader != 'fabric':
        raise ValueError('--menu-only requires Fabric')
    if args.movement and (control or not args.pack or args.freecam or args.first_person or menu_only):
        raise ValueError('--movement requires --pack and its own test profile')
    if args.freecam and (not args.pack or args.bench or resource or args.ysm_test or args.ysm_reopen or args.release):
        raise ValueError('Use --freecam with an ordinary --pack run')
    if (args.cpm or args.first_person or args.emf) and not args.pack:
        raise ValueError('Use --pack to select pinned compatibility mods')
    if args.animation and not (args.bench and args.pack):
        raise ValueError('--animation requires --bench and --pack')
    if args.shader and not resource:
        raise ValueError('Use --flight or --animation with --shader')
    cloth = not (args.no_cloth or resource or menu_only)
    cfg = TARGETS[version].copy()
    if loader not in ('fabric', cfg['loader']):
        raise ValueError(f'{loader} is unavailable for {version}')
    suite = 'compat' if args.pack else 'clean'
    if control:
        suite = 'control-flight' if resource else 'control'
    elif args.animation:
        suite = 'animated-before' if args.release else 'animated'
    elif args.flight:
        suite = 'flight'
    elif args.movement:
        suite = 'movement'
    elif args.bench:
        suite = 'bench-before' if args.release else 'bench'
    elif args.ysm_test or args.ysm_reopen:
        if args.ysm_legacy:
            suite = 'ysm-legacy'
        elif version == '1.20.1' and not any('openysm' in f.name.lower() for f in args.mod):
            suite = 'ysm-release'
        else:
            suite = 'ysm'
    project = prepare(version, cloth and not control, suite=suite)
    props = project / 'gradle.properties'
    if args.loader_version:
        if not re.fullmatch(r'[\w.+-]+', args.loader_version):
            raise ValueError(args.loader_version)
        key = ('fabric_loader' if loader == 'fabric' else loader) + '_version='
        text = re.sub('^' + key + '.*', key + args.loader_version, props.read_text(encoding='utf8'), flags=re.M)
        props.write_text(text, encoding='utf8')
    src = built_project(version) / loader / 'build/libs'
    release = args.release or src / f"realcamera-{version}-{loader}-{cfg['mod']}.jar"
    java_version = int(re.search(r'java_version=(\d+)', (project / 'gradle.properties').read_text()).group(1))
    mods = project / loader / 'run/qa/mods'
    mods.mkdir(exist_ok=True)
    if mods.resolve().parent != mods.parent.absolute() or not (mods.parent / '.realcamera-test').is_file():
        raise ValueError(mods)
    previous = mods.parent / 'staged-mods.json'
    if previous.exists():
        for name in json.loads(previous.read_text()):
            if Path(name).name != name or not name.endswith('.jar'):
                raise ValueError(name)
            (mods / name).unlink(missing_ok=True)
    if any(mods.glob('*.jar')):
        raise ValueError(f'Unexpected mod in {mods}. Use --mod to add optional test jars.')
    files = list(args.mod) if control else [release, *args.mod]
    if args.pack:
        profile = f'{version}-{loader}'
        if args.emf:
            profile += '-emf-' + args.emf
        if profile not in LOCK['profiles']:
            raise ValueError('No pinned profile for ' + profile)
        if args.freecam and 'freecam' not in LOCK['profiles'][profile]:
            raise ValueError('No Freecam build pinned for ' + profile)
        if args.first_person and 'first-person-model' not in LOCK['profiles'][profile]:
            raise ValueError('No First-person Model build pinned for ' + profile)
        omit = list(args.omit)
        if not args.cpm:
            omit.append('custom-player-models')
        files.extend(resolve(profile, args.first_person, omit, args.freecam))
    model = 'Standard player'
    if any('openysm' in f.name.lower() for f in args.mod):
        model = 'OpenYSM'
    elif args.ysm_test or args.ysm_reopen:
        model = 'YSM'
    title = f'{version} {loader} | {model} | {args.label}'
    mixins = driver(project, java_version, title)
    if control:
        step = 'FlightProbe.step(game, System.nanoTime());' if resource else 'capture(game);'
        code = (QA / 'ControlProbe.java.in').read_text(encoding='utf8').replace('@CONTROL_STEP@', step)
        (project / PACKAGE.parent / 'rcprobe/ClientProbe.java').write_text(code, encoding='utf8')
    elif args.movement:
        movement = f'{version}-{loader}-movement'
        extras = LOCK['profiles'].get(movement, {})
        if extras:
            files.extend(resolve(movement))
        test = project / PACKAGE.parent / 'rcprobe'
        send = {'1.19': 'command', '1.19.1': 'commandUnsigned'}.get(version, 'connection.sendCommand')
        code = (QA / 'MovementProbe.java.in').read_text(encoding='utf8')
        code = code.replace('@SEND@', send).replace('@SCALE@', str('pehkui' in extras).lower())
        (test / 'MovementProbe.java').write_text(code, encoding='utf8')
        probe = test / 'ClientProbe.java'
        code = probe.read_text(encoding='utf8').replace('step(game, now);',
                'if (phase == 1) MovementProbe.step(game); else step(game, now);')
        probe.write_text(code, encoding='utf8')
    elif not (resource or args.release or args.ysm_test or args.ysm_reopen or args.bench):
        test = project / PACKAGE.parent / 'rcprobe'
        binding = (project / PACKAGE / 'config/binding/RenderConfig.java').exists()
        code = (QA / 'DraftProbe.java.in').read_text(encoding='utf8')
        code = code.replace('@DISABLE@', 'binding.RenderConfig.' if binding else '')
        code = code.replace('@UV@', 'binding.' if binding else '')
        code = code.replace('@RENDER@', 'renderConfig().' if binding else '')
        if java_version == 17:
            code = code.replace('components.Button;', 'components.AbstractWidget;').replace(', Button.class,', ', AbstractWidget.class,')
        (test / 'DraftProbe.java').write_text(code, encoding='utf8')
        probe = test / 'ClientProbe.java'
        code = probe.read_text(encoding='utf8')
        if args.freecam:
            code = code.replace('FREECAM = false', 'FREECAM = true')
        code = code.replace('preview.onClose();', 'DraftProbe.check((ModelViewScreen) preview);\n                preview.onClose();')
        probe.write_text(code, encoding='utf8')
    if resource:
        stage_animation(project, loader, resource, args.shader, args.bench)
    if args.flight:
        flight(project, mixins, args.shader, args.release is not None, control)
    if args.bench:
        probe = project / PACKAGE.parent / 'rcprobe/ClientProbe.java'
        code = probe.read_text(encoding='utf8').replace('BENCH = false', 'BENCH = true')
        if args.animation:
            source = (QA / 'AnimationWarmup.java.in').read_text(encoding='utf8')
            source = source.replace('@SHADER@', str(bool(args.shader)).lower())
            (probe.parent / 'AnimationWarmup.java').write_text(source, encoding='utf8')
            code = code.replace('// @WARMUP@', 'if (!AnimationWarmup.ready(game)) return;')
        probe.write_text(code, encoding='utf8')
    if args.ysm_test or args.ysm_reopen:
        if (version, loader) not in (('1.21.11', 'fabric'), ('1.20.1', 'forge'), ('1.20.1', 'fabric')):
            raise ValueError('YSM integration fixture supports 1.21.11 Fabric and 1.20.1 Forge/Fabric')
        test = project / PACKAGE.parent / 'rcprobe'
        # A previous target can make a broken Save action appear to work.
        saved = mods.parent / 'config/realcamera/realcamera/rc_ysm_test.json'
        if saved.resolve() != saved.absolute():
            raise ValueError(saved)
        if args.ysm_test:
            saved.unlink(missing_ok=True)
        elif not saved.is_file():
            raise FileNotFoundError(saved)
        code = (QA / 'YsmProbe.java').read_text(encoding='utf-8-sig')
        if version == '1.20.1':
            code = code.replace('import net.minecraft.client.input.KeyEvent;', '')
            code = code.replace('save.onPress(new KeyEvent(257, 0, 0))', 'save.onPress()')
            # The legacy YSM build has no public PlayerCapability. Check its
            # rendered geometry, selected texture and live binding instead.
            code = code[:code.index('                Class<?> playerData')] + code[code.index('                game.options.setCameraType'):]
        if args.ysm_legacy:
            code = code.replace('wine_fox/03_astronaut', 'wine_fox')
        if args.ysm_reopen:
            code = code.replace('REOPEN = false', 'REOPEN = true')
        (test / 'YsmProbe.java').write_text(code, encoding='utf8')
        shutil.copyfile(QA / 'YsmPreviewMixin.java', test / 'mixin/YsmPreviewMixin.java')
        mixins['client'].append('YsmPreviewMixin')
        probe = test / 'ClientProbe.java'
        code = probe.read_text(encoding='utf8').replace('step(game, now);',
                'if (phase == 1) YsmProbe.step(game, now); else step(game, now);')
        probe.write_text(code, encoding='utf8')
    if loader == 'fabric':
        files.extend(dependencies(project, loader, cloth, menu_only))
        if menu_only:
            adapter = project / PACKAGE.parent / 'rcprobe/GameAdapter.java'
            code = adapter.read_text(encoding='utf8')
            code = code.replace('static Screen config() { return null; }', '''static Screen config() {
        try {
            Class<?> menu = Class.forName("com.xtracr.realcamera.config.RealCameraMenu");
            Object factory = menu.getMethod("getModConfigScreenFactory").invoke(menu.getConstructor().newInstance());
            Class<?> type = Class.forName("com.terraformersmc.modmenu.api.ConfigScreenFactory");
            if (type.getMethod("create", Screen.class).invoke(factory, (Object) null) != null)
                throw new IllegalStateException("Exposed a config screen without Cloth Config");
            System.out.println("RC_TEST Mod Menu without Cloth Config passed");
            return null;
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }''')
            adapter.write_text(code, encoding='utf8')
        task = fabric(project, mixins, java_version, control)
    elif loader == 'neoforge':
        task = neoforge(project, mixins, release, cloth)
        if args.standalone:
            import standalone
            if args.loader_version:
                cfg['loader_version'] = args.loader_version
            files.append(standalone.neoforge_driver(project))
            files.extend(dependencies(project, loader, cloth))
    elif loader == 'forge':
        import standalone
        files.append(standalone.forge_driver(project, mixins, cfg))
        files.extend(dependencies(project, loader, cloth))
    else:
        raise ValueError(loader)
    for p in files:
        if (mods / p.name).exists() or not p.is_file() or p.suffix != '.jar':
            raise ValueError(p)
    previous.write_text(json.dumps([p.name for p in files]))
    for p in files:
        print('Staging', p.name, flush=True)
        shutil.copyfile(p, mods / p.name)
    if loader == 'forge' or (loader == 'neoforge' and args.standalone):
        passed = standalone.launch(project, args.label, cfg)
    else:
        passed = run(version, loader, args.label, project, task)
    return record(project, loader, args.label, passed)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('version')
    parser.add_argument('loader', choices=('fabric', 'neoforge', 'forge'))
    parser.add_argument('--label', default='packaged')
    parser.add_argument('--ysm-legacy', action='store_true', help='Test the built-in wine_fox model on YSM 1.1.5')
    parser.add_argument('--mod', action='append', type=Path, default=[])
    parser.add_argument('--release', type=Path)
    mode = parser.add_mutually_exclusive_group()
    parser.add_argument('--control', action='store_true', help='Load third-person player rendering without Real Camera')
    mode.add_argument('--ysm-test', action='store_true')
    mode.add_argument('--ysm-reopen', action='store_true')
    mode.add_argument('--movement', action='store_true', help='Exercise walking, crouch rules, jump and scale')
    mode.add_argument('--flight', type=Path, metavar='ANIMATION_ZIP', help='Test a local Detailed Animations resource pack')
    parser.add_argument('--shader', type=Path, metavar='SHADER_ZIP', help='Activate an existing local Iris shader pack')
    parser.add_argument('--animation', type=Path, metavar='ZIP', help='Warm up and benchmark with a local animation pack')
    parser.add_argument('--emf', choices=['3.1', '3.1.1', '3.2.4'], help='Use a pinned historical EMF profile')
    parser.add_argument('--pack', action='store_true', help='Stage the pinned mod compatibility profile')
    parser.add_argument('--cpm', action='store_true', help='Also include Customizable Player Models where published')
    parser.add_argument('--first-person', action='store_true', help='Also include First Person Model from the profile')
    parser.add_argument('--freecam', action='store_true', help='Include Freecam and test switching cameras in game')
    parser.add_argument('--omit', action='append', default=[], help='Exclude a project by its slug')
    parser.add_argument('--standalone', action='store_true', help='Launch the official NeoForge client on Windows x64')
    parser.add_argument('--no-cloth', action='store_true')
    parser.add_argument('--menu-only', action='store_true', help='Use Mod Menu without Cloth Config on Fabric')
    mode.add_argument('--bench', action='store_true', help='Extend warm-up and measure four ten-second windows')
    parser.add_argument('--loader-version', help='Override loader version for the isolated client')
    args = parser.parse_args()
    with single_client():
        sys.exit(0 if main(args) else 1)
