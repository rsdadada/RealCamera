"""Cache SHA-512 pinned, optional Modrinth compatibility fixtures. Never included in a release."""
from hashlib import sha512
from pathlib import Path
from urllib.parse import unquote, urlsplit
from urllib.request import Request, urlopen

from client import BUILD
from checks import LOCK


def resolve(key, first_person=False, omit=(), freecam=False):
    for name, version in LOCK['profiles'][key].items():
        if (name in omit or (name == 'first-person-model' and not first_person)
                or (name == 'freecam' and not freecam)):
            continue
        file = LOCK['files'][version]
        url = urlsplit(file['url'])
        basename = unquote(url.path.rsplit('/', 1)[-1])
        if (url.scheme != 'https' or url.hostname != 'cdn.modrinth.com' or
                not basename.endswith('.jar') or Path(basename).name != basename):
            raise ValueError(file)
        expected = file['sha512']
        cached = BUILD / 'mods' / (expected + '.jar')
        cached.parent.mkdir(parents=True, exist_ok=True)
        if cached.is_file():
            data = cached.read_bytes()
        else:
            request = Request(file['url'], headers={'User-Agent': 'RealCamera-Compatibility-Checks/1.0 (local development)'})
            with urlopen(request, timeout=60) as stream:
                data = stream.read()
        if sha512(data).hexdigest() != expected:
            raise ValueError('Wrong SHA-512 for ' + basename)
        if not cached.exists():
            cached.write_bytes(data)
        dest = BUILD / 'qa-mods' / key / basename
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(data)
        yield dest
