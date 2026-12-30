# Additional client builds

[中文](README_ZH.md) · [Client tests](TESTING.md) · [Configuration](../README.md#configuration-06)

Each jar targets **one exact Minecraft version and one loader**. Extract the archive and copy only the matching Real Camera jar into your instance's `mods` folder. Remove other copies of Real Camera from that instance. Back up your camera settings before trying a different version.

| Minecraft | Java | Fabric API | Second loader |
|---|---:|---|---|
| 26.4.1 | 25 | 0.170.1+26.4.1 | NeoForge 26.4.1.7-beta |
| 1.21.11 | 21 | 0.141.7+1.21.11 | NeoForge 21.11.48 |
| 1.21.10 | 21 | 0.138.4+1.21.10 | NeoForge 21.10.64 |
| 1.21.9 | 21 | 0.134.1+1.21.9 | NeoForge 21.9.16-beta |
| 1.21.5 | 21 | 0.128.2+1.21.5 | NeoForge 21.5.101 |
| 1.21.3 | 21 | 0.114.1+1.21.3 | NeoForge 21.3.100 |
| 1.21.2 | 21 | 0.106.1+1.21.2 | NeoForge 21.2.1-beta |
| 1.20.6 | 21 | 0.100.8+1.20.6 | NeoForge 20.6.144 |
| 1.20.5 | 21 | 0.97.8+1.20.5 | NeoForge 20.5.21-beta |
| 1.19.1 | 17 | 0.58.5+1.19.1 | Forge 42.0.9 |
| 1.19 | 17 | 0.58.0+1.19 | Forge 41.1.0 |

The table lists build versions. Fabric uses Loader 0.20.1 and requires Fabric API. Cloth Config enables the configuration screen. Mod Menu is optional on Fabric. Model View and the F6 toggle work without either. See [targets.json](targets.json) for dependency ranges and optional mod versions.

## Build

Use a full Git clone with the maintenance branches available. A source zip or a shallow checkout lacks the pinned commits. Install Python 3.11 or later and Git. Use JDK 25 for Gradle and make the target JDKs available as local Gradle toolchains. The first build needs access to the normal game, loader and Maven repositories.

Run these commands at the repository root. The Python scripts use only the standard library.

```shell
python ports/build.py 1.21.11 26.4.1
python ports/package.py 1.21.11 26.4.1
```

Use `all` in place of version numbers for the 11 rows above. Find the installable jars under `build/releases/<minecraft>/` and the combined archive at `build/releases/realcamera-ports.zip`. The archive contains a SHA-256 manifest. The [client ports workflow](../.github/workflows/ports.yml) also builds the matrix in groups. The ordinary root Gradle build and release workflow keep their existing target.

The optional `1.21.1` target reproduces an older animation issue. It must be built explicitly and stays out of `all`.

## How the ports are maintained

[build.py](build.py) generates separate Gradle projects in `build/ports/<minecraft>`. It reads four pinned revisions from local Git objects without switching branches. Every project uses the same Gradle wrapper. Game-specific changes are ordinary unified diffs in [patches](patches). Each layer is applied once, in the order given by `LAYERS`.

| Source family | Layers |
|---|---|
| 1.20.1 | 1.19, then the 1.19.1 delta |
| 1.21.1/dev | 1.20.6 with a 1.20.5 delta, or 1.21.3 with a 1.21.5 delta. 1.21.2 shares 1.21.3 sources. |
| 26.1/dev | 1.21.11, then a shared 1.21.10 and 1.21.9 delta |
| 26.4/dev | 26.4.1 |

Shared animation handling lives in [shared](shared). The [Iris accessor](compileOnly/LevelRendererAccessor.java) supplies the optional method descriptor at compile time. [verify.py](verify.py) rejects jars that contain the stub or test driver. It also checks class versions, runtime names, access wideners, mixin entries, loader metadata, bundled dependencies and licenses. For 1.20.5, [neo205.py](neo205.py) derives local Gradle metadata from the original hash-checked NeoForge and NeoForm archives.

To edit the 1.21.11 layer, first generate its project and open `build/ports/1.21.11` in your IDE.

```shell
python ports/build.py 1.21.11 --prepare
# Edit the generated module sources, then save the delta.
python ports/record.py 1.21.11
python ports/build.py 1.21.11 1.21.10 1.21.9
python ports/build.py 1.21.11 1.21.10 1.21.9 --check
```

Record parent and child source edits together when necessary. Edit shared Java files, tests, build templates and version pins directly under `ports/`. Generation refuses to overwrite unrecorded source edits. Record or copy changes **before** cleaning the root build directory. Packaging checks the generated inputs and the two jar hashes against the last successful build.
