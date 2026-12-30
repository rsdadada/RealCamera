"""Read the mod and build tool versions from the same properties used by the development project."""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
PROPERTIES = dict(line.split('=', 1) for line in (HERE.parent / 'gradle.properties').read_text(encoding='utf8').splitlines()
                  if '=' in line and not line.startswith('#'))
DEVELOPMENT = PROPERTIES['minecraft_version']
TARGETS = json.loads((HERE / 'targets.json').read_text(encoding='utf8'))
SHARED = {
    'mod': PROPERTIES['mod_version'],
    'loom': PROPERTIES['loom_version'],
    'fabric_loader': PROPERTIES['fabric_loader_version'],
    'moddev': PROPERTIES['moddev_version'],
}
for target in TARGETS.values():
    target.update(SHARED)
DEV_TARGET = {
    'java': int(PROPERTIES['java_version']),
    'loader': 'neoforge',
    'loader_version': PROPERTIES['neoforge_version'],
    **SHARED,
    'api': PROPERTIES['fabric_api_version'],
    'cloth': PROPERTIES['cloth_config_version'],
    'modmenu': PROPERTIES['modmenu_version'],
    'control': True,
}
