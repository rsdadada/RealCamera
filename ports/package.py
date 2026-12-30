"""Collect verified installable jars. Keep development artifacts and local test fixtures out of the archive."""
import argparse
from zipfile import ZipFile, ZipInfo

from build import BUILD, digest, generate, verify_build, versions_for
from qa.checks import check_run


def collect(versions, labels):
    items = {}
    for version in versions:
        project = generate(version, check=True)
        for jar, sha in verify_build(project).items():
            loader = jar.parents[2].name
            for label in labels:
                check_run(version, loader, label, jar, sha)
            items[f'{version}/{jar.name}'] = (jar, sha)
    return items


def package(versions, labels=()):
    items = collect(versions, labels)
    out = BUILD / 'releases'
    if out.resolve() != out.absolute():
        raise ValueError(out)
    out.mkdir(exist_ok=True)
    suffix = 'ports' if versions == versions_for(['all']) else '-'.join(versions)
    archive = out / f'realcamera-{suffix}.zip'
    checksums = ''.join(f'{sha}  {name}\n' for name, (_, sha) in items.items()).encode()
    with ZipFile(archive.with_suffix('.tmp'), 'w') as bundle:
        for name, (jar, sha) in items.items():
            target = out / name
            if target.resolve() != target.absolute():
                raise ValueError(target)
            target.parent.mkdir(exist_ok=True)
            target.write_bytes(jar.read_bytes())
            if digest(target) != sha:
                raise ValueError(target)
            bundle.writestr(ZipInfo(name), target.read_bytes())
        bundle.writestr(ZipInfo('SHA256SUMS.txt'), checksums)
    archive.with_suffix('.tmp').replace(archive)
    archive.with_suffix('.sha256').write_bytes(checksums)
    print(f'{len(items)} jars in {archive} (SHA-256 {digest(archive)})')
    return archive


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('versions', nargs='+', help='Exact Minecraft versions or all')
    parser.add_argument('--require-run', action='append', default=[], metavar='LABEL',
                        help='Require a passing local client run with the exact jar hash. Repeat for multiple profiles.')
    args = parser.parse_args()
    package(versions_for(args.versions), args.require_run)
