"""Adapt the last NeoForge 1.20.5 userdev bundle to ModDevGradle's metadata format.

1.20.5 predates the publication of Gradle module metadata. Read the original
tool and library coordinates from the vendor's two config.json files. Only
the build cache contains downloaded jars. The mod ships none of them.
"""
from pathlib import Path
import hashlib
import json
import urllib.request
import zipfile

NEO = '20.5.21-beta'
FORM = '1.20.5-20240423.152201'
GROUP = 'net.neoforged'
MAVEN = 'https://maven.neoforged.net/releases/net/neoforged/'
HASHES = {
    'userdev.jar': 'be86e07a44fbb21e15a4f8dc4fedf176546b5707e50016bc24b8df7f0c0d82c0',
    'universal.jar': '060f9d9860cf79aed21f724d854cede4058d0b6f55771c38e4af2df1eb77b13c',
    'sources.jar': '6da7785e56ac3e17c3ff506d51f75df118acafd20f9dd46c9eaf5787024ae46d',
    'zip': '5b931f13cda4bd7d8d2ea6b333e479fde0113b6e57ef6a14a6b627db1ff54d6b'
}


def fetch(base, module, version, suffix):
    folder = base / module / version
    folder.mkdir(parents=True, exist_ok=True)
    path = folder / (f'{module}-{version}' + ('.' if suffix == 'zip' else '-') + suffix)
    if not path.exists() or hashlib.sha256(path.read_bytes()).hexdigest() != HASHES[suffix]:
        url = MAVEN + path.relative_to(base).as_posix()
        with urllib.request.urlopen(url, timeout=90) as response:
            data = response.read()
        if hashlib.sha256(data).hexdigest() != HASHES[suffix]:
            raise ValueError('Unexpected content from ' + url)
        path.write_bytes(data)
    return path


def dependency(coord, capability=None, transitive=False):
    key, _, ext = coord.partition('@')
    group, module, version, *classifier = key.split(':')
    dep = dict(group=group, module=module, version={'requires': version})
    if capability:
        dep['requestedCapabilities'] = [dict(group=group, name=capability)]
    if not transitive:
        dep['excludes'] = [dict(group='*', module='*')]
    if classifier or ext == 'zip':
        artifact = dict(name=module, type=ext or 'jar', extension=ext or 'jar')
        if classifier:
            artifact['classifier'] = classifier[0]
        dep['thirdPartyCompatibility'] = dict(artifactSelector=artifact)
    return dep


def variant(name, attrs, deps=(), asset=None, capability=None, version=NEO):
    data = dict(name=name, attributes={'org.gradle.' + k: v for k, v in attrs.items()})
    if deps:
        data['dependencies'] = list(deps)
    if asset:
        data['files'] = [dict(name=asset.name, url=asset.name, size=asset.stat().st_size,
                              sha256=hashlib.sha256(asset.read_bytes()).hexdigest())]
    if capability:
        data['capabilities'] = [dict(group=GROUP, name=capability, version=version)]
    return data


def publish(folder, name, version, variants):
    path = folder / f'{name}-{version}.module'
    obj = dict(formatVersion='1.1', component=dict(group=GROUP, module=name, version=version), variants=variants)
    path.write_text(json.dumps(obj, indent=2), encoding='utf8')


def prepare(build):
    base = build / 'neo205/net/neoforged'
    neo = fetch(base, 'neoforge', NEO, 'userdev.jar')
    uni = fetch(base, 'neoforge', NEO, 'universal.jar')
    sources = fetch(base, 'neoforge', NEO, 'sources.jar')
    form = fetch(base, 'neoform', FORM, 'zip')
    with zipfile.ZipFile(neo) as z:
        config_file = neo.parent / f'neoforge-{NEO}-moddev-config.json'
        config_file.write_bytes(z.read('config.json'))
        config = json.loads(config_file.read_bytes())
    with zipfile.ZipFile(form) as z:
        description = json.loads(z.read('config.json'))
    if config['mcp'] != f'{GROUP}:neoform:{FORM}@zip':
        raise ValueError(config['mcp'])
    tools = list(dict.fromkeys(t['version'] for t in description['functions'].values()))
    api = [dependency(c) for c in description['libraries']['joined']]
    mc = dependency(GROUP + ':minecraft-dependencies:1.20.5', transitive=True)
    java = {'jvm.version': 21}
    publish(form.parent, 'neoform', FORM, [
        variant('neoformData', java, [dependency(t) for t in tools], form, 'neoform', FORM),
        variant('neoformRuntimeElements', dict(java, usage='java-runtime'), [mc], None, 'neoform-dependencies', FORM),
        variant('neoformApiElements', dict(java, usage='java-api'), [*api, mc], None, 'neoform-dependencies', FORM)
    ])
    common = {'dependency.bundling': 'external'}
    data = dict(common, category='data')
    library = dict(common, category='library')
    form_id = config['mcp'].split('@')[0]
    libs = [dependency(form_id, 'neoform-dependencies', True), dependency(config['mcp'])]
    libs += [dependency(c) for c in config['libraries'] if not c.startswith(form_id)]
    modules = [dependency(c) for c in config['modules']]
    publish(neo.parent, 'neoforge', NEO, [
        variant('modDevBundle', data, [dependency(form_id, 'neoform', True)], neo, 'neoforge-moddev-bundle'),
        variant('modDevConfig', data, asset=config_file, capability='neoforge-moddev-config'),
        variant('universalJar', dict(library, libraryelements='jar', usage='java-runtime'), asset=uni),
        variant('sourcesElements', dict(common, category='documentation', docstype='sources', usage='java-runtime'), asset=sources),
        variant('modDevApiElements', dict(library, usage='java-api'), libs, capability='neoforge-dependencies'),
        variant('modDevRuntimeElements', dict(library, usage='java-runtime'), libs, capability='neoforge-dependencies'),
        variant('modDevModulePath', library, modules, capability='neoforge-moddev-module-path')
    ])


if __name__ == '__main__':
    prepare(Path(__file__).resolve().parents[1] / 'build')
