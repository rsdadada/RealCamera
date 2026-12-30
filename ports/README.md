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

Install Python 3.11 or later and Git. Use JDK 25 for Gradle and make the target JDKs available as local Gradle toolchains. The first build needs access to the normal game, loader and Maven repositories.

Run these commands at the repository root. The Python scripts use only the standard library.

```shell
python ports/build.py 1.21.11 26.4.1
python ports/package.py 1.21.11 26.4.1
```

Use `all` in place of version numbers for the 11 rows above. Find the installable jars under `build/releases/<minecraft>/` and the combined archive at `build/releases/realcamera-ports.zip`. The archive contains a SHA-256 manifest. The [client ports workflow](../.github/workflows/ports.yml) also builds the matrix in groups. The ordinary root Gradle build and release workflow keep their existing target.

The optional maintenance targets `1.20.1` (Fabric and Forge) and `1.21.1` (Fabric and NeoForge) exercise legacy bindings and animation compatibility. Build them explicitly with `python ports/build.py 1.20.1 1.21.1`. They stay out of the eleven-version archive. The development client still builds with the normal Gradle tasks at the repository root.

## Maintaining a port

Edit shared behavior, translations and unit tests in the root modules. [build.py](build.py) copies the sources and Gradle files from **the current checkout**, including uncommitted edits. It then applies loader and game API changes from [patches](patches) in the order declared by `PARENTS`. A patch that no longer applies stops the build. Normal builds require no branch switches or historical Git objects.

| Starting point | Clients derived from it |
|---|---|
| Development checkout | 26.4.1 and 1.21.11 |
| 1.21.11 | 1.21.10 and 1.21.9 share a layer |
| 1.21.10 | 1.21.3 and 1.21.2 share a layer |
| 1.21.3 | 1.21.5 and 1.21.1 |
| 1.21.1 | 1.20.6 |
| 1.20.6 | 1.20.5 and 1.20.1 |
| 1.20.1 | 1.19, followed by 1.19.1 |

The build takes the mod version from [gradle.properties](../gradle.properties). Change Minecraft and dependency pins in [targets.json](targets.json). The 1.20.5 build derives local Gradle metadata from the checksum-verified NeoForge and NeoForm archives using [neo205.py](neo205.py).

For a game-specific change, first generate the project, then edit its files under `build/ports/<minecraft>/`. For example, a 1.21.11 rendering change can be recorded and checked with the following commands.

```shell
python ports/build.py 1.21.11 --prepare
# Edit build/ports/1.21.11, then review and commit the resulting patch.
python ports/record.py 1.21.11
python ports/tests/test_ports.py
python ports/build.py 1.21.11 1.21.10 1.21.9
python ports/build.py 1.21.11 1.21.10 1.21.9 --check
```

Record parent and child edits together when necessary. Generation protects unrecorded changes, but a root Gradle clean removes the entire build directory. Save local changes before cleaning. [verify.py](verify.py) checks the final jars for loader metadata, runtime names, access wideners, bytecode versions, entry points, mixins, libraries and licenses. It rejects the [compile-only Iris type](../common/src/irisApi/java/net/irisshaders/iris/mixin/LevelRendererAccessor.java) and test drivers. Packaging verifies the generated source and jar hashes before collecting the files.
