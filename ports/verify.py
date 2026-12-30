"""Validate the actual runnable jars, including namespaces, entry points and all referenced mixins."""
import hashlib
import json
import re
import tomllib
from zipfile import ZipFile

PACKAGE = 'com/xtracr/realcamera/'


def check_jar(path, loader, mc, cfg):
    def require(condition, message):
        if not condition:
            raise ValueError(f'{path.name}: {message}')

    with ZipFile(path) as jar:
        entries = set(jar.namelist())
        require(b'Copyright (c) 2022 xTracr' in jar.read('LICENSE'), 'missing license')
        require(len(entries) == len(jar.namelist()) and jar.testzip() is None, 'duplicate or corrupt zip entries')
        for name in entries:
            require(not name.startswith('net/irisshaders/'), 'compile-only Iris stub in release')
            require('/qa/' not in name and 'rcprobe' not in name and 'ClientProbe' not in name, name)
            if name.endswith('.class'):
                data = jar.read(name)
                require(data[:4] == b'\xca\xfe\xba\xbe' and int.from_bytes(data[6:8], 'big') == cfg['java'] + 44,
                        'unexpected bytecode level in ' + name)
                require(b'RC_TRACE' not in data and b'RC_TEST' not in data, 'debug code in ' + name)
        core = jar.read(PACKAGE + 'RealCameraCore.class')
        if loader == 'fabric':
            meta = json.loads(jar.read('fabric.mod.json'))
            require(meta['id'] == 'realcamera' and meta['version'] == cfg['mod'] and meta['environment'] == 'client',
                    'wrong Fabric mod metadata')
            deps = meta['depends']
            require(deps['minecraft'] == mc and deps['java'] == '>=' + str(cfg['java']), 'wrong game or Java range')
            require(('fabric' if mc.startswith('1.19') else 'fabric-api') in deps, 'missing Fabric API')
            require(meta['icon'] in entries, 'missing icon')
            for classes in meta['entrypoints'].values():
                for name in classes:
                    require(name.replace('.', '/') + '.class' in entries, 'missing entry point ' + name)
            configs = meta['mixins']
            mapped = cfg['java'] < 25
            namespace = b'intermediary' if mapped else b'official'
            require(jar.read(meta['accessWidener']).splitlines()[0].split()[-1] == namespace, 'wrong access widener')
            require((b'net/minecraft/class_' in core) == mapped, 'wrong runtime namespace')
            if mc.startswith('1.19'):
                require(any(entry['file'] in entries and '/joml-' in entry['file'] for entry in meta['jars']),
                        'missing embedded JOML')
        else:
            neo = loader == 'neoforge'
            manifest = 'META-INF/neoforge.mods.toml' if neo else 'META-INF/mods.toml'
            info = tomllib.loads(jar.read(manifest).decode('utf8'))
            mod, = info['mods']
            require(mod['modId'] == 'realcamera' and mod['version'] == cfg['mod'], 'wrong mod metadata')
            require(mod['iconFile' if cfg['java'] == 25 else 'logoFile'] in entries, 'missing icon')
            deps = {entry['modId']: entry for entry in info['dependencies']['realcamera']}
            require(deps['minecraft']['versionRange'] == '[' + mc + ']', 'wrong game range')
            require(deps[loader]['versionRange'] == cfg['loader_range'], 'wrong loader range')
            require(deps['cloth_config']['versionRange'] == cfg['cloth_range'], 'wrong Cloth Config range')
            require(PACKAGE + ('RealCameraNeoForge' if neo else 'RealCameraForge') + '.class' in entries,
                    'missing loader entry point')
            if neo:
                configs = [m['config'] for m in info['mixins']]
            else:
                configs = ['realcamera-common.mixins.json']
                require(b'MixinConfigs: realcamera-common.mixins.json' in jar.read('META-INF/MANIFEST.MF'),
                        'missing Forge MixinConfigs')
                require(re.search(rb'm_\d+_', core), 'Forge jar is not reobfuscated')
                refmap = json.loads(jar.read(configs[0]))['refmap']
                require(json.loads(jar.read(refmap))['mappings'], 'empty Forge refmap')
                if mc.startswith('1.19'):
                    nested = json.loads(jar.read('META-INF/jarjar/metadata.json'))['jars']
                    require(any(j['identifier']['artifact'] == 'joml' and j['path'] in entries for j in nested),
                            'missing jar-in-jar JOML')
        require('realcamera-common.mixins.json' in configs, 'common mixin config not enabled')
        for name in configs:
            mixins = json.loads(jar.read(name))
            if 'plugin' in mixins:
                require(mixins['plugin'].replace('.', '/') + '.class' in entries, 'missing mixin plugin')
            for group in ['mixins', 'client', 'server']:
                for cls in mixins.get(group, []):
                    target = (mixins['package'] + '.' + cls).replace('.', '/') + '.class'
                    require(target in entries, 'missing ' + target)
    return hashlib.sha256(path.read_bytes()).hexdigest()


def verify(project, cfg):
    mc = project.name
    results = {}
    for loader in ('fabric', cfg['loader']):
        name = f"realcamera-{mc}-{loader}-{cfg['mod']}.jar"
        jar = project / loader / 'build/libs' / name
        results[jar] = check_jar(jar, loader, mc, cfg)
        print('OK', name, results[jar])
    return results
