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

安装 Python 3.11 或更高版本、Git 和 JDK 25，使用 JDK 25 启动 Gradle，并确保 Gradle 能找到目标所需的 JDK。首次构建需要联网获取游戏、加载器和 Maven 依赖。

在仓库根目录执行以下命令。脚本只使用 Python 标准库。

```shell
python ports/build.py 1.21.11 26.4.1
python ports/package.py 1.21.11 26.4.1
```

将版本号替换为 `all` 即可构建表中全部 11 个版本。可安装的 JAR 位于 `build/releases/<游戏版本>/`，完整压缩包为 `build/releases/realcamera-ports.zip`，包内有 SHA-256 校验清单。[客户端构建工作流](../.github/workflows/ports.yml)会按版本分组构建。原有的根项目 Gradle 命令和发布流程继续使用所在分支的目标版本。

维护目标 `1.20.1`（Fabric 和 Forge）与 `1.21.1`（Fabric 和 NeoForge）用于验证旧绑定和动画兼容性。使用 `python ports/build.py 1.20.1 1.21.1` 单独构建。这两个版本不进入上表的 11 版本合集。开发版继续使用仓库根目录的 Gradle 任务构建。

## 如何维护

通用逻辑、语言文件和单元测试直接修改根项目对应模块。[build.py](build.py) 读取**当前工作树**中的源码和 Gradle 文件，包括尚未提交的修改，再按 `PARENTS` 指定的顺序应用[版本差异](patches)。补丁冲突会中止构建。生成过程无需切换分支，也不依赖其他分支的提交记录。

| 起点 | 衍生版本 |
|---|---|
| 当前开发版 | 26.4.1 和 1.21.11 |
| 1.21.11 | 1.21.10 与 1.21.9 共用适配 |
| 1.21.10 | 1.21.3 与 1.21.2 共用适配 |
| 1.21.3 | 1.21.5 和 1.21.1 |
| 1.21.1 | 1.20.6 |
| 1.20.6 | 1.20.5 和 1.20.1 |
| 1.20.1 | 1.19，随后是 1.19.1 |

模组版本来自根目录的 [gradle.properties](../gradle.properties)。游戏版本和依赖在 [targets.json](targets.json) 中维护。1.20.5 使用 [neo205.py](neo205.py) 校验官方 NeoForge 与 NeoForm 文件，并从中生成本地 Gradle 元数据。

要调整特定游戏版本，请先生成项目，再编辑 `build/ports/<游戏版本>/` 中的文件。下面以 1.21.11 的渲染适配为例。

```shell
python ports/build.py 1.21.11 --prepare
# 编辑 build/ports/1.21.11 后记录差异，审阅生成的补丁。
python ports/record.py 1.21.11
python ports/tests/test_ports.py
python ports/build.py 1.21.11 1.21.10 1.21.9
python ports/build.py 1.21.11 1.21.10 1.21.9 --check
```

父版本与子版本的差异可以同时记录。生成器会保护未记录的本地修改，但在根目录执行 Gradle clean 会移除整个 build 目录，清理前请保存修改。[verify.py](verify.py) 会检查加载器声明、运行时名称、访问权限、字节码、入口、Mixin、嵌套依赖和许可证，并拒绝包含[编译占位接口](../common/src/irisApi/java/net/irisshaders/iris/mixin/LevelRendererAccessor.java)或测试驱动的成品。打包前还会核对生成源码和 JAR 的哈希。
