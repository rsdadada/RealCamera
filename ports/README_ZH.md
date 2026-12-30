# 其他客户端版本

[English](README.md) · [实测方法与结果](TESTING.md) · [绑定教程](../README_ZH.md#配置06)

每个 JAR 只对应一个游戏版本和一个加载器。解压后把匹配的 Real Camera 文件放进该实例的 `mods` 目录，同一实例只保留一份。更换版本前建议备份镜头配置。

| Minecraft | Java | Fabric API | 另一加载器 |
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

表内列的是构建所用版本。Fabric 使用 Loader 0.20.1，需要安装 Fabric API。配置界面需要 Cloth Config，Fabric 上的 Mod Menu 可选。未安装这两个可选模组时，仍能使用 F6 和模型视图。各依赖的声明范围和可选模组版本见 [targets.json](targets.json)。

## 构建

请完整克隆仓库，保留各维护分支的历史。浅克隆和源码压缩包可能缺少移植所需的基线提交。安装 Python 3.11 或更高版本、Git 和 JDK 25，使用 JDK 25 启动 Gradle，并确保 Gradle 能找到目标所需的 JDK。首次构建需要联网获取游戏、加载器和 Maven 依赖。

在仓库根目录执行以下命令。脚本只使用 Python 标准库。

```shell
python ports/build.py 1.21.11 26.4.1
python ports/package.py 1.21.11 26.4.1
```

将版本号替换为 `all` 即可构建表中全部 11 个版本。可安装的 JAR 位于 `build/releases/<游戏版本>/`，完整压缩包为 `build/releases/realcamera-ports.zip`，包内有 SHA-256 校验清单。[客户端构建工作流](../.github/workflows/ports.yml)会按版本分组构建。原有的根项目 Gradle 命令和发布流程继续使用所在分支的目标版本。

额外保留了用于复现历史动画问题的 `1.21.1`。需要时单独指定这个版本，`all` 不包含它。

## 维护方式

[build.py](build.py) 从本地 Git 历史读取四个固定提交，无需切换分支。每个游戏版本生成一个独立 Gradle 工程，路径为 `build/ports/<游戏版本>`。所有工程共用同一个 Gradle Wrapper。各版本的差异保存在 [patches](patches)，按 `LAYERS` 的顺序应用。

| 基线 | 生成方式 |
|---|---|
| 1.20.1 | 先生成 1.19，再应用 1.19.1 的差异 |
| 1.21.1/dev | 1.20.5 基于 1.20.6。1.21.2 与 1.21.3 共用源码，1.21.5 基于 1.21.3 |
| 26.1/dev | 先生成 1.21.11，再应用 1.21.10 和 1.21.9 共用的差异 |
| 26.4/dev | 生成 26.4.1 |

动画状态保护放在 [shared](shared)。[Iris 接口声明](compileOnly/LevelRendererAccessor.java)只在编译期提供方法签名。[verify.py](verify.py) 会检查字节码、运行时命名、访问权限、Mixin 入口、加载器元数据、内嵌依赖和许可证，发现测试模组或编译期接口被打包时会中止。对于 1.20.5，[neo205.py](neo205.py) 会校验官方 NeoForge 和 NeoForm 文件，再从中生成本地 Gradle 元数据。

以调整 1.21.11 为例，先生成工程，用 IDE 打开 `build/ports/1.21.11`。

```shell
python ports/build.py 1.21.11 --prepare
# 修改生成工程的模块源码，再保存差异
python ports/record.py 1.21.11
python ports/build.py 1.21.11 1.21.10 1.21.9
python ports/build.py 1.21.11 1.21.10 1.21.9 --check
```

同时修改父子两层时，在同一条 `record.py` 命令中指定两个版本。共用源码、测试、构建模板和版本号直接在 `ports/` 里修改。生成脚本会拒绝覆盖未记录的源码改动。清理根工程的 `build` 目录前，请先记录或备份这些改动。打包脚本会核对生成文件和两个 JAR 的哈希，避免混用旧产物。
